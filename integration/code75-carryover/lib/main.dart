import 'dart:convert';
import 'dart:typed_data';

import 'package:flutter/services.dart';
import 'package:flutter/widgets.dart';
import 'package:quran_tarteel/quran_tarteel.dart';

import 'carryover_port.dart';
import 'qcf_word_coordinates.dart';

const _channel = MethodChannel('haafidh/tajweedformer/v1');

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
          call.argument<String>('key')!,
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
        await _model?.close();
        _model = null;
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
    final generation = call.argument<int>('generation')!;
    _generation = generation;
    try {
      final request =
          jsonDecode(call.argument<String>('passage')!) as Map<String, dynamic>;
      await _disableSharing(_client!);
      final port = await CarryoverPort.open(_model!);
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
        MatchingStrictness.values.byName(
          request['v4MatchingStrictness'] as String? ?? 'normal',
        ),
      );
      port.words.listen((event) {
        if (_generation != generation ||
            event.verdict == WordEvaluationVerdict.skipped) {
          return;
        }
        final coordinates = _scope[(event.surah, event.ayah)];
        if (coordinates == null) return;
        final word = coordinates.qcfWordFor(event.wordInAyah);
        final key = (event.surah, event.ayah, word);
        if (_locations.containsKey(key)) return;
        _locations[key] = {
          'surah': event.surah,
          'ayah': event.ayah,
          'word': word,
        };
        _snapshotChanged = true;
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
        wordOneBased: 1,
        writtenWordCount: first.writtenWords,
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

  Future<String?> _push(MethodCall call) async {
    final session = _checkedSession(call);
    final pcm = call.argument<Uint8List>('pcm')!;
    if (pcm.isEmpty || pcm.length.isOdd) throw FormatException('PCM16 frame');
    final bytes = ByteData.sublistView(pcm);
    final samples = Int16List(pcm.length ~/ 2);
    for (var index = 0; index < samples.length; index++) {
      samples[index] = bytes.getInt16(index * 2, Endian.little);
    }
    await session.pushInt16(samples);
    if (!_snapshotChanged) return null;
    _snapshotChanged = false;
    return jsonEncode({
      'type': 'v4_observed',
      'words': _locations.values.toList(),
    });
  }

  Future<String> _finish(MethodCall call) async {
    _checkedSession(call);
    try {
      final batch = await _port!.finishAndCollect();
      return jsonEncode({
        'type': 'v4_carryover_final',
        'generation': _generation,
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
    final generation = call.argument<int>('generation');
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
    _snapshotChanged = false;
    await port?.dispose();
  }
}
