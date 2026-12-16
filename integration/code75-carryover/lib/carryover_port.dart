import 'dart:async';
import 'package:quran_tarteel/quran_tarteel.dart';

import 'qcf_word_coordinates.dart';

MatchingStrictness haafidhMatchingStrictness(Object? preference) =>
    preference == 'easy' ? MatchingStrictness.easy : MatchingStrictness.normal;

/// Transport only. No fault scoring, reclassification or confidence thresholds.
/// The host supplies the exact current reference, the existing SDK session and
/// a single microphone owner. Original events stay available to the caller.
class CarryoverPort {
  CarryoverPort._(this.scorer, this.binder) {
    _events = scorer.carryoverEvents.listen((event) {
      if (event is WordMatchedEvent) {
        final key = (event.surah, event.ayah, event.wordInAyah);
        if (event.isRight || !_nativeWords.containsKey(key)) {
          _nativeWords[key] = event;
        }
        _advanceAtSurahEnd(event);
      }
      if (event is IsolateErrorEvent) {
        _recordFailure(event.error, event.stackTrace ?? StackTrace.current);
      }
      if (event is CarryoverDrainedEvent && event.id == _drainId) {
        final pending = _drain;
        if (pending != null && !pending.isCompleted) {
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
  Completer<List<WordMatchedEvent>>? _drain;
  int _drainId = 0;
  Object? _failure;
  bool _attaching = false;
  bool _finishing = false;
  bool _disposed = false;

  // The binder already reported these errors synchronously through onError.
  static void _ignoreForwardedError(Object error, StackTrace stack) {}

  void _recordFailure(Object error, StackTrace stack) {
    _failure = error;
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

  static Future<CarryoverPort> open(TajweedModel model) async {
    final repository = await QuranRepository.loadBundled();
    final scorer = QuranScorer(
      repository: repository,
      isTajweed: true,
      config: TrackerConfig(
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
    port = CarryoverPort._(scorer, binder);
    return port;
  }

  /// All upstream defaults are retained; only a caller-selected upstream
  /// matching preset may change. The display filter never calls this method.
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
    for (var index = 1; index < passage.length; index++) {
      final previous = passage[index - 1];
      final next = passage[index];
      if (previous.surah != next.surah &&
          previous.ayah == scorer.repository.getSurah(previous.surah).length) {
        _boundaries[(previous.surah, previous.ayah, previous.sourceGroups - 1)] =
            next;
      }
    }
    _passage = passage;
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

  List<QcfWordCoordinates> _passage = const [];

  void _routeTranscript(TranscriptionResult result) {
    _latestTranscript = result;
    final start = _segmentStart;
    scorer.feedTranscript(start == null ? result : _after(result, start));
  }

  void _advanceAtSurahEnd(WordMatchedEvent event) {
    if (!event.isRight || event.endTimestamp <= (_segmentStart ?? 0)) return;
    final next = _boundaries.remove((event.surah, event.ayah, event.wordInAyah));
    if (next == null) return;
    _boundaryCount++;
    _reanchor(next.surah, next.ayah, 0, event.endTimestamp);
  }

  void _reanchor(int surah, int ayah, int wordIndex, double start) {
    _segmentStart = start;
    scorer.setTargetWord(surah: surah, ayah: ayah, wordIndex: wordIndex);
    final latest = _latestTranscript;
    if (latest != null) scorer.feedTranscript(_after(latest, start));
  }

  // Keep the original SDK token timestamps, durations and acoustic metadata.
  // The cut point is a committed word's timestamp from Quran Tarteel.
  static TranscriptionResult _after(TranscriptionResult result, double start) {
    final first = result.timestamps.indexWhere((timestamp) => timestamp > start);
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

  /// A short backward reprise is accepted only when the upstream page-scoped
  /// search uniquely places the unconsumed suffix two or three words earlier.
  /// The search supplies coordinates only. The existing scorer makes every
  /// diagnostic on the replay.
  Future<bool> _recoverReprise() async {
    final latest = _latestTranscript;
    if (_passage.isEmpty || latest == null) return false;
    WordMatchedEvent? last;
    for (final event in _nativeWords.values) {
      if (event.isRight && event.endTimestamp > (last?.endTimestamp ?? 0)) {
        last = event;
      }
    }
    if (last == null || last.endTimestamp < (_segmentStart ?? 0)) return false;
    final suffix = _after(latest, last.endTimestamp);
    if (suffix.tokens.isEmpty) return false;
    final allowedAyahs = {for (final verse in _passage) (verse.surah, verse.ayah)};
    final search = _search ??= VoiceSearchController(repository: scorer.repository);
    await search.startSearch();
    final result = await search.stopSearch(
      suffix.text,
      requireUnique: true,
      ayahFilter: (surah, ayah) => allowedAyahs.contains((surah, ayah)),
    );
    final anchor = result?.topMatch;
    if (anchor == null || anchor.isMultiAyah || anchor.surah != last.surah) {
      return false;
    }
    final lastIndex = scorer.repository.getWordGlobalIndex(
      last.surah, last.ayah, last.wordInAyah,
    );
    final anchorIndex = scorer.repository.getWordGlobalIndex(
      anchor.surah, anchor.ayah, anchor.startWordIdx,
    );
    final back = lastIndex + 1 - anchorIndex;
    if (back != 2 && back != 3) return false;
    _reanchor(anchor.surah, anchor.ayah, anchor.startWordIdx, last.endTimestamp);
    return true;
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
    await binder.finishAndFlush(session);
    _requireAvailable();
    var batch = await _drainAcrossSurahs();
    if (await _recoverReprise()) batch = await _drainAcrossSurahs();
    return batch;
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
