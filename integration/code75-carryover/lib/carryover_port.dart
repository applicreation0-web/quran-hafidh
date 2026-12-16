import 'dart:async';
import 'package:quran_tarteel/quran_tarteel.dart';

/// Transport only. No fault scoring, reclassification or confidence thresholds.
/// The host supplies the exact current reference, the existing SDK session and
/// a single microphone owner. Original events stay available to the caller.
class CarryoverPort {
  CarryoverPort._(this.scorer, this.binder) {
    _events = scorer.carryoverEvents.listen((event) {
      if (event is WordMatchedEvent) _nativeWords.add(event);
      if (event is IsolateErrorEvent) {
        _failure = event.error;
        final pending = _drain;
        if (pending != null && !pending.isCompleted) {
          pending.completeError(event.error, event.stackTrace);
        }
      }
      if (event is CarryoverDrainedEvent && event.id == _drainId) {
        final pending = _drain;
        if (pending != null && !pending.isCompleted) {
          pending.complete(List.unmodifiable(_nativeWords));
        }
      }
    });
    _transcripts = binder.onTranscription.listen((_) {}, onError: _recordFailure);
    _sessionEvents = binder.onSessionEvent.listen((_) {}, onError: _recordFailure);
  }

  late final StreamSubscription<IsolateEvent> _events;
  late final StreamSubscription<TranscriptionResult> _transcripts;
  late final StreamSubscription<TajweedEvent> _sessionEvents;
  final List<WordMatchedEvent> _nativeWords = [];
  Completer<List<WordMatchedEvent>>? _drain;
  int _drainId = 0;
  Object? _failure;
  bool _finishing = false;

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
    return CarryoverPort._(
      scorer,
      TajweedSessionBinder(vocab: model.tokens, scorer: scorer),
    );
  }

  /// All upstream defaults are retained; only a caller-selected upstream
  /// matching preset may change. The display filter never calls this method.
  void setMatchingStrictness(MatchingStrictness preset) {
    scorer.updateConfig(scorer.config.copyWith(matchingStrictness: preset));
  }

  /// The upstream API takes a zero-based word index. Haafidh/QCF uses one-based
  /// coordinates. The host must verify the coordinate mapping before calling.
  Future<void> attach(TajweedSession session, {
    required int surah, required int ayah, required int wordOneBased,
  }) async {
    if (_session != null || _finishing) throw StateError('A take is already open');
    if (_failure != null) throw StateError('Failed port must be recreated');
    _nativeWords.clear();
    if (surah < 1 || surah > 114 || ayah < 1 || wordOneBased < 1) {
      throw ArgumentError('Invalid Quran coordinate');
    }
    scorer.setTargetWord(surah: surah, ayah: ayah, wordIndex: wordOneBased - 1);
    await binder.attach(session);
    _session = session;
  }

  /// Returns the ordered native batch only after the actual scorer worker
  /// acknowledges the queued final transcript. Timeout means technical failure.
  Future<List<WordMatchedEvent>> finishAndCollect({
    Duration timeout = const Duration(seconds: 30),
  }) async {
    final session = _session;
    if (session == null || _finishing) throw StateError('No available take');
    _finishing = true;
    try {
      await binder.finishAndFlush(session);
      if (_failure != null) throw StateError('Native transport failed: $_failure');
      final pending = Completer<List<WordMatchedEvent>>();
      _drain = pending;
      scorer.requestCarryoverDrain(++_drainId);
      final batch = await pending.future.timeout(timeout);
      if (_failure != null) throw StateError('Native transport failed: $_failure');
      return batch;
    } catch (error) {
      _failure = error;
      rethrow;
    } finally {
      _drain = null;
      _session = null;
      _finishing = false;
    }
  }

  Future<void> dispose() async {
    if (_session != null) {
      throw StateError('Finish or cancel SDK take before disposing');
    }
    await _events.cancel();
    await _transcripts.cancel();
    await _sessionEvents.cancel();
    await binder.dispose();
    scorer.dispose();
  }
}

/// Lossless projection of public diagnostic fields, not a Hikma verdict.
/// A skipped native word is retained as skipped; no synthetic phoneme error.
Map<String, Object?> encodeNativeWord(WordMatchedEvent event) => {
  'source': 'quran_tarteel',
  'location': {
    'surah': event.surah,
    'ayah': event.ayah,
    'word': event.wordInAyah + 1,
  },
  'sourceWordId': event.wordId,
  'sourceWordIndex': event.wordInAyah,
  'verdict': event.verdict.name,
  'score': event.score,
  'cleanAsr': event.cleanAsr,
  'expectedPhonemes': event.expectedPhonemes,
  'startTimestamp': event.startTimestamp,
  'endTimestamp': event.endTimestamp,
  'errors': event.tajweedErrors?.map((error) => <String, Object?>{
    'category': error.errorType.name,
    'operation': error.speechErrorType.name,
    'expectedPh': error.expectedPh,
    'predictedPh': error.predictedPh,
    'ruleType': error.expectedRule?.ruleType.name,
    'ruleId': error.expectedRule?.ruleId,
    'goldenLen': error.expectedRule?.goldenLen,
    'durationStatus': error.durationStatus?.name,
    'expectedDuration': error.expectedDuration,
    'actualDuration': error.actualDuration,
  }).toList(),
};
