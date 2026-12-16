import 'dart:async';
import 'package:quran_tarteel/quran_tarteel.dart';

import 'qcf_word_coordinates.dart';

/// Transport only. No fault scoring, reclassification or confidence thresholds.
/// The host supplies the exact current reference, the existing SDK session and
/// a single microphone owner. Original events stay available to the caller.
class CarryoverPort {
  CarryoverPort._(this.scorer, this.binder) {
    _events = scorer.carryoverEvents.listen((event) {
      if (event is WordMatchedEvent) _nativeWords.add(event);
      if (event is IsolateErrorEvent) {
        _recordFailure(event.error, event.stackTrace ?? StackTrace.current);
      }
      if (event is CarryoverDrainedEvent && event.id == _drainId) {
        final pending = _drain;
        if (pending != null && !pending.isCompleted) {
          pending.complete(List.unmodifiable(_nativeWords));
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
  final List<WordMatchedEvent> _nativeWords = [];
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
