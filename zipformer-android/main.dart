// Haafidh transport only; recognition, alignment and error detection remain upstream.
import 'dart:io';
import 'package:flutter/services.dart';
import 'package:flutter/widgets.dart';
import 'package:quran_library/src/tasmee/core/services/tasmee_reference_store.dart';
import 'package:quran_library/src/tasmee/engine/sherpa_zipformer_engine.dart';

const _channel = MethodChannel('haafidh/phonetic_batch_v1');
bool _busy = false;

void main() {
  WidgetsFlutterBinding.ensureInitialized();
  _channel.setMethodCallHandler((call) async {
    if (call.method == 'ready') return {'protocol': 1, 'mode': 'batch_only'};
    if (call.method != 'analysePage') throw MissingPluginException();
    if (_busy) throw PlatformException(code: 'busy');
    _busy = true;
    SherpaZipformerEngine? engine;
    var stage = 'input';
    try {
      final args = Map<String, dynamic>.from(call.arguments as Map);
      final page = args['page'] as int;
      final source = File(args['wav'] as String);
      final model = File(args['model'] as String);
      if (page < 1 || page > 604 || !await source.exists() ||
          !await model.exists() || await source.length() <= 44 ||
          await source.length() > 32 * 1024 * 1024) {
        throw PlatformException(code: 'invalid_input');
      }
      final verses = (args['verses'] as List).map((v) {
        final pair = List<int>.from(v as List);
        if (pair.length != 2 || pair[0] < 1 || pair[0] > 114 || pair[1] < 1) {
          throw PlatformException(code: 'invalid_reference');
        }
        return (suraIdx: pair[0], ayaIdx: pair[1]);
      }).toList(growable: false);
      if (verses.isEmpty || verses.length > 100 || verses.toSet().length != verses.length) {
        throw PlatformException(code: 'invalid_reference');
      }
      for (var i = 1; i < verses.length; i++) {
        final a = verses[i-1], b = verses[i];
        if (!((a.suraIdx == b.suraIdx && b.ayaIdx == a.ayaIdx + 1) ||
              (b.suraIdx == a.suraIdx + 1 && b.ayaIdx == 1))) {
          throw PlatformException(code: 'invalid_reference');
        }
      }
      stage = 'initialization';
      engine = SherpaZipformerEngine(modelPath: model.path);
      await engine.initialize();
      if (!await engine.isHealthy()) throw PlatformException(code: 'unavailable');
      stage = 'reference';
      final range = TasmeeReferenceStore.instance.buildRange(verses);
      if (range == null || range.verses.length != verses.length) {
        throw PlatformException(code: 'invalid_reference');
      }
      stage = 'inference';
      final timer = Stopwatch()..start();
      final result = await engine.correctRecitation(wavBytes: await source.readAsBytes(), range: range);
      timer.stop();
      stage = 'serialization';
      // Raw results are evidence only. Host must qualify/filter before showing any alert.
      // No journal, microphone, page navigation or text-reveal callback exists here.
      return {
        'page': page, 'hasMatch': result.hasMatch, 'elapsedMs': timer.elapsedMilliseconds,
        'errors': [for (final e in result.errors) {
          'type': e.errorType, 'operation': e.speechErrorType,
          'surah': e.suraIdx, 'ayah': e.ayaIdx,
          'word': e.wordIdx == null ? null : e.wordIdx! + 1,
          'wordText': e.wordText, 'expected': e.expectedPh, 'predicted': e.predictedPh,
          // Official rule metadata for controlled diagnostics; no extra acoustic rules.
          'rules': [for (final rule in [
            ...e.refTajweedRules, ...e.insertedTajweedRules,
            ...e.replacedTajweedRules, ...e.missingTajweedRules,
          ]) rule.nameEn],
        }],
      };
    } catch (e) {
      // No raw recording, paths or phonetic text in system logs.
      if (e is PlatformException) rethrow;
      // Fixed diagnostic codes only: never expose paths, audio, text or exception messages.
      final kind = e is MissingPluginException ? 'plugin' :
          e is FileSystemException ? 'file' :
          e is ArgumentError ? 'argument' :
          e is StateError ? 'state' : 'other';
      throw PlatformException(code: 'analysis_${stage}_$kind');
    } finally {
      try { engine?.dispose(); } finally { _busy = false; }
    }
  });
}
