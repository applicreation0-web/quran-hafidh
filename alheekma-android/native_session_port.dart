// Pure B integration boundary. No microphone implementation, recognition,
// realignment, retry heuristic or rendering policy belongs here.
import 'dart:async';
import 'package:quran_library/src/tasmee/engine/recitation.dart';
import 'package:quran_library/src/tasmee/engine/recitation_session.dart';
import 'package:quran_library/src/tasmee/engine/recitation_state.dart';
import 'package:quran_library/src/tasmee/engine/quran_reference.dart';
import 'package:quran_library/src/tasmee/engine/models/recitation_result.dart';
import 'package:quran_library/src/tasmee/engine/tasmee_error_kind.dart';

typedef NativeWordDone = void Function(
  int verseIdx, int wordIdx, TasmeeErrorKind kind, TasmeeWordMistake? mistake,
);

/// One official session, owned by the native module. The host must serialize
/// commands and never acquire a second microphone. All indices and verdicts
/// are returned unchanged; Haafidh alone decides how to paint its Mushaf.
/// The user controls the end of a multipage take, not an automatic endpoint.
class NativeSessionPort {
  RecitationSession? _session;
  String? _modelPath;
  Completer<void>? _retryDone;
  StreamSubscription<RecitationState>? _retryState;

  Future<void> initialize(String modelPath) async {
    if (_session != null) throw StateError('Native session already open');
    if (_modelPath == modelPath && Recitation.isInitialized &&
        Recitation.isOffline) return;
    _modelPath = null;
    await Recitation.initZipformer(modelPath: modelPath);
    if (!Recitation.isOffline || !await Recitation.isEngineHealthy()) {
      Recitation.reset();
      throw StateError('Official offline model unavailable');
    }
    _modelPath = modelPath;
  }

  Future<void> start({
    required QuranReferenceRange range,
    required NativeWordDone onWordDone,
    required void Function(int, int) onRangeWord,
    required void Function() onRangeComplete,
    required void Function() onEndpoint,
  }) async {
    if (_session != null || !Recitation.isOffline || _modelPath == null) {
      throw StateError('Native session unavailable');
    }
    final session = Recitation.createSession(range: range);
    _session = session;
    session.onWordDone = onWordDone;
    session.onRangeWord = onRangeWord;
    session.onRangeComplete = onRangeComplete;
    session.onEndpoint = onEndpoint;
    await session.startLive();
    _requireState(session, RecitationState.recording);
  }

  /// Same short batch session as TasmeeCtrl.startWordRetry. The upstream
  /// recorder owns its silence endpoint, duration limit and temporary WAV.
  Future<void> startRetry({
    required QuranReferenceRange range,
    required void Function() onReady,
  }) async {
    if (_session != null || !Recitation.isOffline || _modelPath == null) {
      throw StateError('Native retry unavailable');
    }
    final session = Recitation.createSession(range: range);
    _session = session;
    final done = Completer<void>();
    _retryDone = done;
    _retryState = session.state.listen((state) {
      if ((state == RecitationState.finished || state == RecitationState.error) &&
          !done.isCompleted) {
        done.complete();
        onReady();
      }
    });
    await session.start(
      stopAfterSilence: const Duration(milliseconds: 1200),
      maxDuration: const Duration(seconds: 8),
      ignoreInitial: const Duration(milliseconds: 400),
    );
    _requireState(session, RecitationState.recording);
  }

  Future<RecitationResult> _stopRetry(RecitationSession session) async {
    try {
      if (session.state.value == RecitationState.recording) await session.stop();
      if (session.state.value == RecitationState.processing) await _retryDone!.future;
      _requireState(session, RecitationState.finished);
      final result = session.result.value;
      if (result == null) throw StateError('Native retry result unavailable');
      return result;
    } finally {
      await _retryState?.cancel();
      _retryState = null;
      _retryDone = null;
      session.dispose();
      _session = null;
    }
  }

  Future<void> pause() async {
    final session = _requireSession();
    await session.pauseLive();
    _requireState(session, RecitationState.paused);
  }

  Future<void> resume() async {
    final session = _requireSession();
    await session.resumeLive();
    _requireState(session, RecitationState.recording);
  }

  Future<RecitationResult> stop() async {
    final session = _requireSession();
    if (_retryDone != null) return _stopRetry(session);
    await session.stopLive();
    _requireState(session, RecitationState.finished);
    final result = session.result.value;
    if (result == null) throw StateError('Native result unavailable');
    _detach(session);
    _session = null;
    return result;
  }

  /// Cancellation releases the official recorder before resetting its engine.
  /// The result of a cancelled take is deliberately not delivered to Haafidh.
  Future<void> close() async {
    final session = _session;
    if (session != null && _retryDone != null) {
      try { await _stopRetry(session); } finally {
        Recitation.reset();
        _modelPath = null;
      }
      return;
    }
    if (session != null) {
      _detach(session);
      try {
        if (session.isLive.value) await session.stopLive();
      } finally {
        session.dispose();
        _session = null;
        Recitation.reset();
        _modelPath = null;
      }
    } else {
      Recitation.reset();
      _modelPath = null;
    }
  }

  RecitationSession _requireSession() {
    final session = _session;
    if (session == null) throw StateError('Native session closed');
    return session;
  }

  void _requireState(RecitationSession session, RecitationState expected) {
    if (session.state.value != expected) {
      throw StateError('Official session did not reach ${expected.name}');
    }
  }

  void _detach(RecitationSession session) {
    session.onWordDone = null;
    session.onRangeWord = null;
    session.onRangeComplete = null;
    session.onEndpoint = null;
  }
}
