import 'dart:async';
import 'package:quran_tarteel/quran_tarteel.dart';

import 'qcf_word_coordinates.dart';

MatchingStrictness haafidhMatchingStrictness(Object? preference) =>
    preference == 'easy' ? MatchingStrictness.easy : MatchingStrictness.normal;

/// Transport only. No fault scoring, reclassification or confidence thresholds.
/// The host supplies the exact current reference, the existing SDK session and
/// a single microphone owner. Original events stay available to the caller.
class CarryoverPort {
  CarryoverPort._(this.scorer, this.binder, this._onFailure) {
    _events = scorer.carryoverEvents.listen((event) {
      if (event is WordMatchedEvent) {
        final key = (event.surah, event.ayah, event.wordInAyah);
        if (event.isRight || !_nativeWords.containsKey(key)) {
          _nativeWords[key] = event;
        }
        _advanceAtSurahEnd(event);
      }
      if (event is AutoReanchorEvent) {
        _positionRevision++;
      }
      if (event is IsolateErrorEvent) {
        _recordFailure(event.error, event.stackTrace ?? StackTrace.current);
      }
      if (event is CarryoverDrainedEvent && event.id == _drainId) {
        final pending = _drain;
        if (pending != null && !pending.isCompleted) {
          _lastDrain = event;
          pending.complete(List.unmodifiable(_nativeWords.values));
        }
      }
    });
    _transcripts = binder.onTranscription.listen(
      (_) {},
      onError: _ignoreForwardedError,
    );
    _sessionEvents = binder.onSessionEvent.listen((event) {
      if (event is TajweedEnded && event.error != null) {
        _recordFailure(event.error!, StackTrace.current);
      }
    }, onError: _ignoreForwardedError);
  }

  late final StreamSubscription<IsolateEvent> _events;
  late final StreamSubscription<TranscriptionResult> _transcripts;
  late final StreamSubscription<TajweedEvent> _sessionEvents;
  final _nativeWords = <(int, int, int), WordMatchedEvent>{};
  final _boundaries = <(int, int, int), QcfWordCoordinates>{};
  TranscriptionResult? _latestTranscript;
  double? _segmentStart;
  int _boundaryCount = 0;
  VoiceSearchController? _search;
  Future<bool>? _liveSearch;
  int _positionRevision = 0;
  bool _retry = false;
  (int, int, int)? _startLocation;
  final _scopeOffsets = <(int, int), QcfWordCoordinates>{};
  final _wordOffsets = <(int, int), int>{};
  final void Function() _onFailure;
  Completer<List<WordMatchedEvent>>? _drain;
  CarryoverDrainedEvent? _lastDrain;
  int _drainId = 0;
  Object? _failure;
  bool _attaching = false;
  bool _finishing = false;
  bool _disposed = false;

  // The binder already reported these errors synchronously through onError.
  static void _ignoreForwardedError(Object error, StackTrace stack) {}

  void _recordFailure(Object error, StackTrace stack) {
    final firstFailure = _failure == null;
    _failure ??= error;
    if (firstFailure && !_disposed) _onFailure();
    final pending = _drain;
    if (pending != null && !pending.isCompleted) {
      pending.completeError(error, stack);
    }
  }

  final QuranScorer scorer;
  final TajweedSessionBinder binder;
  TajweedSession? _session;
  Stream<WordMatchedEvent> get words => scorer.onWordEvaluated;
  Stream<AutoReanchorEvent> get reanchors => scorer.onAutoReanchored;

  static Future<CarryoverPort> open(
    TajweedModel model, {
    required bool retry,
    required void Function() onFailure,
  }) async {
    final repository = await QuranRepository.loadBundled();
    final scorer = QuranScorer(
      repository: repository,
      isTajweed: true,
      config: TrackerConfig(
        enableAutoReanchor: !retry,
        tajweed: TajweedConfig(
          qalqalahTau: TajweedTakeDecoder.requireValidatedQalqalahTau(model),
        ),
      ),
    );
    await scorer.initialize();
    late final CarryoverPort port;
    final binder = TajweedSessionBinder(
      vocab: model.tokens,
      scorer: scorer,
      routeTranscript: (result) => port._routeTranscript(result),
      onError: (error, stack) => port._recordFailure(error, stack),
    );
    port = CarryoverPort._(scorer, binder, onFailure).._retry = retry;
    return port;
  }

  /// Choose an upstream matching preset independently of the display filter.
  void setMatchingStrictness(MatchingStrictness preset) {
    scorer.updateConfig(scorer.config.copyWith(matchingStrictness: preset));
  }

  /// Use the verified coordinate mapping to target the upstream source group.
  Future<void> attach(
    TajweedSession session, {
    required int surah,
    required int ayah,
    required int wordOneBased,
    required int writtenWordCount,
    List<QcfWordCoordinates> passage = const [],
  }) async {
    if (_disposed || _session != null) throw StateError('Port is unavailable');
    if (_failure != null) throw StateError('Failed port must be recreated');
    final coordinates = QcfWordCoordinates(
      surah: surah,
      ayah: ayah,
      writtenWords: writtenWordCount,
      sourceGroups: scorer.repository.getVerse(surah, ayah).wordCount,
    );
    final sourceIndex = coordinates.firstSourceIndexFor(wordOneBased);
    _nativeWords.clear();
    _lastDrain = null;
    for (var index = 1; index < passage.length; index++) {
      final previous = passage[index - 1];
      final next = passage[index];
      if (previous.surah != next.surah &&
          previous.ayah == scorer.repository.getSurah(previous.surah).length) {
        _boundaries[(previous.surah, previous.ayah, previous.sourceGroups - 1)] =
            next;
      }
    }
    var offset = 0;
    for (final verse in passage) {
      final key = (verse.surah, verse.ayah);
      _scopeOffsets[key] = verse;
      _wordOffsets[key] = offset;
      offset += verse.writtenWords;
    }
    _startLocation = (surah, ayah, sourceIndex);
    _attaching = true;
    _session = session;
    try {
      scorer.setTargetWord(surah: surah, ayah: ayah, wordIndex: sourceIndex);
      await binder.attach(session);
      _requireAvailable();
    } catch (error, stack) {
      _recordFailure(error, stack);
      rethrow;
    } finally {
      _attaching = false;
    }
  }

  void _routeTranscript(TranscriptionResult result) {
    _latestTranscript = result;
    final start = _segmentStart;
    scorer.feedTranscript(start == null ? result : _after(result, start));
    if (_liveSearch != null || _finishing || _disposed || _failure != null) {
      return;
    }
    _liveSearch = _findLiveReprise().whenComplete(() => _liveSearch = null);
  }

  Future<bool> _findLiveReprise() async {
    try {
      await _drainAcrossSurahs();
      return await _recoverReprise(finalizing: false);
    } catch (error, stack) {
      _recordFailure(error, stack);
      return false;
    }
  }

  void _advanceAtSurahEnd(WordMatchedEvent event) {
    if (!event.isRight || event.endTimestamp <= (_segmentStart ?? 0)) return;
    final next = _boundaries.remove((event.surah, event.ayah, event.wordInAyah));
    if (next == null) return;
    _boundaryCount++;
    _reanchor(next.surah, next.ayah, 0, event.endTimestamp);
  }

  void _reanchor(int surah, int ayah, int wordIndex, double start) {
    _positionRevision++;
    _segmentStart = start;
    scorer.setTargetWord(surah: surah, ayah: ayah, wordIndex: wordIndex);
    final latest = _latestTranscript;
    if (latest != null) scorer.feedTranscript(_after(latest, start));
  }

  // Keep the original SDK token timestamps, durations and acoustic metadata.
  // The cut point is a committed word's timestamp from Quran Tarteel.
  static TranscriptionResult _after(
    TranscriptionResult result, double start, {bool includeStart = false}
  ) {
    final first = result.timestamps.indexWhere(
      (timestamp) => timestamp > start || (includeStart && timestamp == start),
    );
    if (first < 0) {
      return TranscriptionResult(
        text: '',
        isFinal: result.isFinal,
        streamEpoch: result.streamEpoch,
      );
    }
    final tokens = result.tokens.sublist(first);
    return TranscriptionResult(
      text: tokens.join(),
      isFinal: result.isFinal,
      startTime: result.startTime,
      tokens: tokens,
      timestamps: result.timestamps.sublist(first),
      durations: result.durations.sublist(first),
      neuralAcoustics: result.neuralAcoustics.sublist(first),
      streamEpoch: result.streamEpoch,
      audioElapsedSeconds: result.audioElapsedSeconds,
    );
  }

  /// Use the native page-scoped search for the buffered suffix. It supplies
  /// only coordinates. The scorer evaluates all words on replay.
  Future<bool> _recoverReprise({required bool finalizing}) async {
    final transcript = _latestTranscript;
    if (_scopeOffsets.isEmpty || transcript == null || _disposed ||
        (!finalizing && _finishing)) return false;
    final last = _lastScopedObservation();
    if (last == null && !_retry) return false;
    final start = last?.endTimestamp ?? -1.0;
    if (start <= (_segmentStart ?? -2.0)) return false;
    final suffix = _after(transcript, start);
    if (suffix.tokens.isEmpty) return false;

    final revision = _positionRevision;
    final search = _search ??= VoiceSearchController(repository: scorer.repository);
    await search.preloadIndex();
    if (_disposed) return false;
    bool onPage(int surah, int ayah) => _scopeOffsets.containsKey((surah, ayah));
    final result = finalizing
        ? await search.stopSearch(suffix.text, requireUnique: true, ayahFilter: onPage)
        : await search.processRealtime(suffix.text, ayahFilter: onPage);
    final anchor = result?.topMatch;
    if (_disposed || (!finalizing && _finishing) || revision != _positionRevision ||
        !identical(last, _lastScopedObservation()) || anchor == null ||
        _latestTranscript?.streamEpoch != transcript.streamEpoch ||
        !_after(_latestTranscript!, start).text.startsWith(suffix.text)) return false;

    final anchorAyah = anchor.isMultiAyah ? anchor.ayah : anchor.startAyah;
    final anchorIndex = anchor.isMultiAyah ? anchor.wordIdx : anchor.startWordIdx;
    final anchorPosition = _writtenPosition(anchor.surah, anchorAyah, anchorIndex);
    final origin = last == null ? _startLocation! : (last.surah, last.ayah, last.wordInAyah);
    final originPosition = _writtenPosition(origin.$1, origin.$2, origin.$3);
    if (anchorPosition == null || originPosition == null) return false;
    final back = originPosition + (last == null ? 0 : 1) - anchorPosition;
    if (back < 1 || back > 3) return false;
    _reanchor(anchor.surah, anchorAyah, anchorIndex, start);
    return true;
  }

  int? _writtenPosition(int surah, int ayah, int sourceIndex) {
    final scope = _scopeOffsets[(surah, ayah)];
    if (scope == null || sourceIndex < 0 || sourceIndex >= scope.sourceGroups) {
      return null;
    }
    return _wordOffsets[(surah, ayah)]! + scope.qcfWordFor(sourceIndex);
  }

  WordMatchedEvent? _lastScopedObservation() {
    WordMatchedEvent? last;
    for (final event in _nativeWords.values) {
      if (event.isRight && _scopeOffsets.containsKey((event.surah, event.ayah)) &&
          event.endTimestamp > (last?.endTimestamp ?? 0)) last = event;
    }
    return last;
  }

  void _requireAvailable() {
    if (_disposed) throw StateError('Take cancelled');
    final failure = _failure;
    if (failure != null) throw failure;
  }

  /// The timeout bounds the SDK finish and the ordered worker acknowledgement.
  Future<List<WordMatchedEvent>> finishAndCollect({
    Duration timeout = const Duration(seconds: 30),
  }) async {
    final session = _session;
    if (session == null || _attaching || _finishing) {
      throw StateError('No available take');
    }
    _requireAvailable();
    _finishing = true;
    try {
      final batch = await _finish(session).timeout(timeout);
      _requireAvailable();
      _session = null;
      return batch;
    } catch (error, stack) {
      _recordFailure(error, stack);
      rethrow;
    } finally {
      _drain = null;
      _finishing = false;
    }
  }

  Future<List<WordMatchedEvent>> _finish(TajweedSession session) async {
    await _liveSearch;
    await binder.finishAndFlush(session);
    _requireAvailable();
    var batch = await _drainAcrossSurahs();
    if (await _recoverReprise(finalizing: true)) batch = await _drainAcrossSurahs();
    if (_replayTerminalGap()) batch = await _drainAcrossSurahs();
    return batch;
  }

  // With the full Surah as reference, skipping an unrecognized penultimate
  // group normally requires a following matched word. At the end of the
  // selected passage that evidence is necessarily out of scope. Replay only
  // the unused final suffix against the real passage boundary. The original
  // native scorer still decides both verdicts; no audio or words are inferred.
  bool _replayTerminalGap() {
    final transcript = _latestTranscript;
    final drain = _lastDrain;
    final cut = drain?.suffixStartSeconds;
    if (_retry || _disposed || _scopeOffsets.isEmpty || transcript == null ||
        !transcript.isFinal || drain == null || !drain.isFinal || cut == null ||
        !cut.isFinite || cut < 0 || cut < (_segmentStart ?? 0)) return false;
    final end = _scopeOffsets.values.last;
    if (drain.surah != end.surah || end.sourceGroups != end.writtenWords ||
        end.sourceGroups < 2) return false;
    final endExclusive = scorer.repository.getAyahStartGlobalIndex(
      end.surah, end.ayah,
    ) + end.sourceGroups;
    // Exactly the penultimate native group is unresolved and no next-page
    // audio may be required. Do not infer this cursor from projected words.
    if (drain.cursor != endExclusive - 2 ||
        endExclusive >= scorer.repository.getSurahWords(end.surah).length) {
      return false;
    }
    final terminal = (end.surah, end.ayah, end.sourceGroups - 1);
    if (_nativeWords[terminal]?.isRight == true ||
        !transcript.timestamps.contains(cut)) return false;
    final suffix = _after(transcript, cut, includeStart: true);
    if (suffix.tokens.isEmpty) return false;
    scorer.setTargetSurah(
      end.surah,
      startGlobalWord: drain.cursor,
      carryoverEndExclusive: endExclusive,
    );
    scorer.feedTranscript(suffix);
    return true;
  }

  Future<List<WordMatchedEvent>> _drainAcrossSurahs() async {
    while (true) {
      final count = _boundaryCount;
      final words = await _drainScorer();
      if (count == _boundaryCount) return words;
    }
  }

  Future<List<WordMatchedEvent>> _drainScorer() {
    final pending = Completer<List<WordMatchedEvent>>();
    _drain = pending;
    scorer.requestCarryoverDrain(++_drainId);
    return pending.future;
  }

  /// Cancels any open SDK take and discards all output from this port.
  Future<void> dispose() async {
    if (_disposed) return;
    _disposed = true;
    final session = _session;
    _session = null;
    _recordFailure(StateError('Take cancelled'), StackTrace.current);
    try {
      await _events.cancel();
      await _transcripts.cancel();
      await _sessionEvents.cancel();
      await binder.dispose();
      if (session != null) await session.cancel();
    } finally {
      _search?.dispose();
      scorer.dispose();
    }
  }
}

/// Lossless projection of public diagnostic fields, not a Hikma verdict.
/// A skipped native word is retained as skipped; no synthetic phoneme error.
Map<String, Object?> encodeNativeWord(
  WordMatchedEvent event, {
  QcfWordCoordinates? coordinates,
}) => {
  'source': 'quran_tarteel',
  'location': {
    'surah': event.surah,
    'ayah': event.ayah,
    'word': coordinates?.qcfWordFor(event.wordInAyah) ?? event.wordInAyah + 1,
  },
  'sourceWordId': event.wordId,
  'sourceWordIndex': event.wordInAyah,
  'verdict': event.verdict.name,
  'score': event.score,
  'cleanAsr': event.cleanAsr,
  'expectedPhonemes': event.expectedPhonemes,
  'startTimestamp': event.startTimestamp,
  'endTimestamp': event.endTimestamp,
  'errors': event.tajweedErrors
      ?.map(
        (error) => <String, Object?>{
          'category': error.errorType.name,
          'priority': error.priority,
          'operation': error.speechErrorType.name,
          'expectedPh': error.expectedPh,
          'predictedPh': error.predictedPh,
          'ruleType': error.expectedRule?.ruleType.name,
          'ruleId': error.expectedRule?.ruleId,
          'goldenLen': error.expectedRule?.goldenLen,
          'durationStatus': error.durationStatus?.name,
          'expectedDuration': error.expectedDuration,
          'actualDuration': error.actualDuration,
        },
      )
      .toList(),
};
