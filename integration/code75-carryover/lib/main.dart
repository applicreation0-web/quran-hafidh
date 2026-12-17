import 'dart:async';
import 'dart:convert';
import 'dart:typed_data';

import 'package:flutter/services.dart';
import 'package:flutter/widgets.dart';
import 'package:quran_tarteel/quran_tarteel.dart';

import 'carryover_port.dart';
import 'qcf_word_coordinates.dart';

const _channel = MethodChannel('haafidh/tajweedformer/v1');

T _argument<T>(MethodCall call, String key) {
  return (call.arguments as Map<Object?, Object?>)[key] as T;
}

Future<void> main() async {
  WidgetsFlutterBinding.ensureInitialized();
  final capture = _NativePcmCapture();
  _channel.setMethodCallHandler(capture.handle);
  await _channel.invokeMethod<void>('ready');
}

/// Headless endpoint for Android's recorder. Uses only SDK push sessions and
/// does not persist PCM. The page request contains ordered QCF coordinates.
final class _NativePcmCapture {
  TajweedClient? _client;
  TajweedModel? _model;
  CarryoverPort? _port;
  TajweedSession? _session;
  int? _generation;
  bool _closed = false;
  Future<void> _tail = Future<void>.value();
  final _scope = <(int, int), QcfWordCoordinates>{};
  final _locations = <(int, int, int), Map<String, Object?>>{};
  final _observedGroups = <(int, int, int)>{};
  bool _snapshotChanged = false;

  Future<Object?> handle(MethodCall call) {
    final result = _tail.then((_) => _handle(call));
    _tail = result.then<void>((_) {}, onError: (Object _) {});
    return result;
  }

  Future<Object?> _handle(MethodCall call) async {
    try {
      return await _dispatch(call);
    } on TajweedError catch (error) {
      final code = RegExp(r'^[A-Za-z0-9_]{1,60}$').hasMatch(error.code)
          ? error.code
          : 'TRANSPORT';
      throw PlatformException(code: 'V4_$code');
    } on PlatformException {
      rethrow;
    } on MissingPluginException {
      rethrow;
    } catch (_) {
      throw PlatformException(code: 'V4_TRANSPORT');
    }
  }

  Future<Object?> _dispatch(MethodCall call) async {
    if (_closed) throw StateError('Capture closed');
    switch (call.method) {
      case 'initialize':
        final client = _client ??= await TajweedClient.create(
          _argument<String>(call, 'key'),
        );
        await _disableSharing(client);
        _model ??= await client.model();
        return null;
      case 'start':
        return _start(call);
      case 'frame':
        return _push(call);
      case 'end':
        return _finish(call);
      case 'close':
        _closed = true;
        await _releaseTake();
        try {
          await _model?.close();
        } finally {
          _model = null;
          await _client?.close();
          _client = null;
        }
        return null;
      default:
        throw MissingPluginException();
    }
  }

  Future<void> _disableSharing(TajweedClient client) async {
    await client.sharing.setOn(false);
    if (await client.sharing.isOn()) throw StateError('Sharing is enabled');
  }

  Future<Object?> _start(MethodCall call) async {
    if (_generation != null || _model == null) {
      throw StateError('Capture unavailable');
    }
    final generation = _argument<int>(call, 'generation');
    _generation = generation;
    try {
      final request =
          jsonDecode(_argument<String>(call, 'passage'))
              as Map<String, dynamic>;
      await _disableSharing(_client!);
      final port = await CarryoverPort.open(
        _model!,
        retry: request.containsKey('v4StartWord'),
        onFailure: () {
          if (_generation == generation) {
            unawaited(_channel.invokeMethod<void>('captureFailed', generation)
                .catchError((Object _) {}));
          }
        },
      );
      _port = port;
      for (final verse in request['v4ReferenceVerses'] as List<dynamic>) {
        final surah = verse['surah'] as int;
        final ayah = verse['ayah'] as int;
        _scope[(surah, ayah)] = QcfWordCoordinates(
          surah: surah,
          ayah: ayah,
          writtenWords: verse['words'] as int,
          sourceGroups: port.scorer.repository.getVerse(surah, ayah).wordCount,
        );
      }
      final first = _scope.values.first;
      port.setMatchingStrictness(
        haafidhMatchingStrictness(request['v4MatchingStrictness']),
      );
      port.words.listen((event) {
        if (_generation == generation) _noteWord(event);
      });
      final session = await _model!.session(
        options: const TajweedSessionOptions(
          heads: TajweedTakeDecoder.activeHeads,
          topK: TajweedTakeDecoder.defaultTopK,
        ),
      );
      _session = session;
      await port.attach(
        session,
        surah: first.surah,
        ayah: first.ayah,
        wordOneBased: request['v4StartWord'] as int? ?? 1,
        writtenWordCount: first.writtenWords,
        passage: _scope.values.toList(),
      );
      final diagnosis = await _client!.diagnose();
      final lease = diagnosis.protectedModel;
      final refresh = lease?.refreshAfter;
      final due =
          refresh != null &&
          (lease?.lease == 'grace' ||
              (lease?.lease == 'valid' &&
                  diagnosis.connection == 'none' &&
                  DateTime.now().millisecondsSinceEpoch ~/ 1000 >= refresh));
      return due ? refresh : null;
    } catch (_) {
      await _releaseTake();
      rethrow;
    }
  }

  void _noteWord(WordMatchedEvent event) {
    final coordinates = _scope[(event.surah, event.ayah)];
    if (coordinates == null || event.verdict == WordEvaluationVerdict.skipped) {
      return;
    }
    final word = coordinates.qcfWordFor(event.wordInAyah);
    final firstGroup = coordinates.firstSourceIndexFor(word);
    final following = word < coordinates.writtenWords
        ? coordinates.firstSourceIndexFor(word + 1)
        : coordinates.sourceGroups;
    _observedGroups.add((event.surah, event.ayah, event.wordInAyah));
    for (var index = firstGroup; index < following; index++) {
      if (!_observedGroups.contains((event.surah, event.ayah, index))) return;
    }
    final key = (event.surah, event.ayah, word);
    if (_locations.containsKey(key)) return;
    _locations[key] = {'surah': event.surah, 'ayah': event.ayah, 'word': word};
    _snapshotChanged = true;
  }

  Map<String, Object?> _snapshot() => {
    'type': 'v4_observed',
    'words': _locations.values.toList(),
  };

  Future<String?> _push(MethodCall call) async {
    final session = _checkedSession(call);
    final pcm = _argument<Uint8List>(call, 'pcm');
    if (pcm.isEmpty || pcm.length.isOdd) throw FormatException('PCM16 frame');
    final bytes = ByteData.sublistView(pcm);
    final samples = Int16List(pcm.length ~/ 2);
    for (var index = 0; index < samples.length; index++) {
      samples[index] = bytes.getInt16(index * 2, Endian.little);
    }
    await session.pushInt16(samples);
    if (!_snapshotChanged) return null;
    _snapshotChanged = false;
    return jsonEncode(_snapshot());
  }

  Future<String> _finish(MethodCall call) async {
    _checkedSession(call);
    try {
      final batch = await _port!.finishAndCollect();
      for (final event in batch) {
        _noteWord(event);
      }
      return jsonEncode({
        'type': 'v4_carryover_final',
        'generation': _generation,
        'finalObservation': _snapshot(),
        'diagnostics': [
          for (final word in batch)
            encodeNativeWord(
              word,
              coordinates: _scope[(word.surah, word.ayah)],
            ),
        ],
      });
    } finally {
      await _releaseTake();
    }
  }

  TajweedSession _checkedSession(MethodCall call) {
    final generation = _argument<int>(call, 'generation');
    if (_generation == null || _generation != generation || _session == null) {
      throw StateError('Stale capture');
    }
    return _session!;
  }

  Future<void> _releaseTake() async {
    final port = _port;
    _port = null;
    _session = null;
    _generation = null;
    _scope.clear();
    _locations.clear();
    _observedGroups.clear();
    _snapshotChanged = false;
    await port?.dispose();
  }
}
