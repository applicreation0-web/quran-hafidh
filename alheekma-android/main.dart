// Adapter only. Recognition, alignment, and error detection are Quran Library.
import 'dart:convert';
import 'dart:typed_data';

import 'package:flutter/foundation.dart' show listEquals;
import 'package:flutter/services.dart';
import 'package:flutter/widgets.dart';
import 'package:quran_library/src/tasmee/core/services/tasmee_reference_store.dart';
import 'package:quran_library/src/tasmee/engine/live_recitation_engine.dart';
import 'package:quran_library/src/tasmee/engine/models/muaalem_config.dart';
import 'package:quran_library/src/tasmee/engine/models/recitation_result.dart';
import 'package:quran_library/src/tasmee/engine/quran_reference.dart';
import 'package:quran_library/src/tasmee/engine/sherpa_zipformer_engine.dart';
import 'package:quran_library/src/tasmee/engine/tasmee_error_kind.dart';

const channel = MethodChannel('haafidh/alheekma/v1');
typedef WordIndex = ({int verseIdx, int wordIdx});
typedef Json = Map<String, Object?>;

void main() {
  WidgetsFlutterBinding.ensureInitialized();
  final voice = VoiceSession();
  channel.setMethodCallHandler(voice.call);
  channel.invokeMethod<void>('ready');
}

class VoiceSession {
  SherpaZipformerEngine? _engine;
  QuranReferenceRange? _range;
  LiveRecognitionFrame? _partial;
  bool _busy = false;
  List<String>? _evaluatedUnits;
  final _liveCandidates = <WordIndex>{};
  final _reported = <WordIndex>{};

  Future<Object?> call(MethodCall call) async {
    if (_busy) throw PlatformException(code: 'busy');
    _busy = true;
    try {
      final args = Map<Object?, Object?>.from(call.arguments as Map);
      switch (call.method) {
        case 'start':
          await _start(args);
          return null;
        case 'frame':
          return jsonEncode(await _frame(args['pcm'] as Uint8List));
        case 'resume':
          _engine?.onLiveResumed();
          return null;
        case 'end':
          return jsonEncode(await _end());
        case 'close':
          _dispose();
          return null;
        default:
          throw MissingPluginException();
      }
    } on PlatformException {
      rethrow;
    } catch (_) {
      throw PlatformException(code: 'invalid_voice_operation');
    } finally {
      _busy = false;
    }
  }

  Future<void> _start(Map<Object?, Object?> args) async {
    if (_range != null) throw PlatformException(code: 'open_take');
    final passage =
        jsonDecode(args['passage'] as String) as Map<String, dynamic>;
    final surah = passage['surah'] as int;
    final first = passage['fromAyah'] as int;
    final last = passage['toAyah'] as int;
    if (surah < 1 || surah > 114 || first < 1 || last < first || last > 286) {
      throw PlatformException(code: 'invalid_reference');
    }
    final engine = _engine ??= SherpaZipformerEngine(
      modelPath: args['model'] as String,
    );
    await engine.initialize();
    final verses = [
      for (var ayah = first; ayah <= last; ayah++)
        (suraIdx: surah, ayaIdx: ayah),
    ];
    final range = TasmeeReferenceStore.instance.buildRange(verses);
    if (range == null || range.verses.length != verses.length) {
      throw PlatformException(code: 'invalid_reference');
    }
    _range = range;
    _partial = null;
    _evaluatedUnits = null;
    _liveCandidates.clear();
    _reported.clear();
    engine.startLive(
      range: range,
      onPartial: (frame) => _partial = frame,
      onWordDone: (verse, word, kind, mistake) {
        if (kind != TasmeeErrorKind.normal && mistake?.errorType != 'delete') {
          _liveCandidates.add((verseIdx: verse, wordIdx: word));
        }
      },
    );
  }

  Future<List<Json>> _frame(Uint8List bytes) async {
    if (_range == null ||
        bytes.isEmpty ||
        bytes.length > 2560 ||
        bytes.length.isOdd) {
      throw PlatformException(code: 'invalid_pcm');
    }
    final pcm = ByteData.sublistView(bytes);
    final samples = Float32List(bytes.length ~/ 2);
    for (var i = 0; i < samples.length; i++) {
      samples[i] = pcm.getInt16(i * 2, Endian.little) / 32768;
    }
    _engine!.feedPcm(samples);
    final frame = _partial;
    if (frame == null ||
        _liveCandidates.isEmpty ||
        frame.units.isEmpty ||
        listEquals(frame.units, _evaluatedUnits))
      return const [];
    _evaluatedUnits = frame.units;
    final result = await _evaluate(frame);
    // Keep uncorroborated cursor events pending while more audio arrives.
    final credible = _matched(result);
    final accepted = _liveCandidates.where(credible.contains).toList();
    _liveCandidates.removeAll(accepted);
    return _positions(accepted.where(_reported.add));
  }

  Future<RecitationResult> _evaluate(LiveRecognitionFrame frame) => _engine!
      .evaluateLive(config: const MuaalemConfig(), range: _range, frame: frame);

  Set<WordIndex> _matched(RecitationResult result) {
    if (!result.hasMatch) return {};
    final range = _range!;
    final disputed = <WordIndex>{};
    for (final error in result.normalErrors) {
      if (error.uthmaniPos.isEmpty) continue;
      final span = range.spanOfUnit(error.uthmaniPos.first);
      if (span != null)
        disputed.add((verseIdx: span.verseIdx, wordIdx: span.wordIdx));
    }
    return result.matchedWordSpans
        .where((word) => !disputed.contains(word))
        .toSet();
  }

  Future<Json> _end() async {
    final range = _range;
    if (range == null) throw PlatformException(code: 'closed_take');
    try {
      final frame = await _engine!.endLive();
      final result = await _evaluate(frame);
      final bounds = <int, ({int first, int last})>{};
      for (final word in _reported) {
        final old = bounds[word.verseIdx];
        if (old == null) {
          bounds[word.verseIdx] = (first: word.wordIdx, last: word.wordIdx);
        } else {
          bounds[word.verseIdx] = (
            first: word.wordIdx < old.first ? word.wordIdx : old.first,
            last: word.wordIdx > old.last ? word.wordIdx : old.last,
          );
        }
      }
      // Final alignment may help with a word missed between two observed
      // words in its own ayah. It cannot move a valid live observation into
      // a completely different ayah or erase it for a phonetic disagreement.
      final additional = _matched(result).where((word) {
        final bound = bounds[word.verseIdx];
        return !_reported.contains(word) &&
            bound != null &&
            word.wordIdx > bound.first &&
            word.wordIdx < bound.last;
      }).toSet();
      final matched = {..._reported, ...additional};
      final events = _positions(additional);
      final reports = _omissions(range, result, matched);
      final occupied = {for (final report in reports) report['id']};
      for (final skipped in _verseGaps(range, matched)) {
        if (occupied.add(skipped['id'])) {
          events.add(skipped);
          reports.add(skipped);
        }
      }
      return {'events': events, 'reports': reports};
    } finally {
      _dispose();
    }
  }

  void _dispose() {
    _engine?.dispose();
    _engine = null;
    _range = null;
    _partial = null;
    _evaluatedUnits = null;
    _reported.clear();
    _liveCandidates.clear();
  }

  List<Json> _omissions(
    QuranReferenceRange range,
    RecitationResult result,
    Set<WordIndex> matched,
  ) {
    if (!result.hasMatch) return [];
    final deleted = <int>{
      for (final error in result.errors)
        if (error.speechErrorType == 'delete' && error.uthmaniPos.isNotEmpty)
          error.uthmaniPos.first,
    };
    final spans = range.wordSpans;
    WordIndex index(QuranRangeWordSpan span) =>
        (verseIdx: span.verseIdx, wordIdx: span.wordIdx);
    bool isOmitted(QuranRangeWordSpan span) {
      if (matched.contains(index(span))) return false;
      for (var i = span.startUnit; i <= span.endUnit; i++) {
        if (!deleted.contains(i)) return false;
      }
      return true;
    }

    final reports = <Json>[];
    var cursor = 0;
    while (cursor < spans.length) {
      if (!isOmitted(spans[cursor])) {
        cursor++;
        continue;
      }
      final start = cursor;
      while (cursor < spans.length && isOmitted(spans[cursor])) {
        cursor++;
      }
      // Audio must identify both sides. Silence and an unfinished range are not omissions.
      if (start == 0 ||
          cursor == spans.length ||
          !matched.contains(index(spans[start - 1])) ||
          !matched.contains(index(spans[cursor]))) {
        continue;
      }
      final location = _coordinate(index(spans[start]));
      reports.add({
        'type': 'checker',
        'id': '${location['surah']}:${location['ayah']}:${location['word']}',
        'occurrence': 1,
        'state': 'confirmed',
        'errorClass': cursor - start == 1 ? 'omitted_word' : 'skipped_passage',
        'location': location,
        'before': _coordinate(index(spans[start - 1])),
        'after': _coordinate(index(spans[cursor])),
      });
    }
    return reports;
  }

  List<Json> _verseGaps(QuranReferenceRange range, Set<WordIndex> observed) {
    final spans = range.wordSpans;
    WordIndex index(QuranRangeWordSpan span) =>
        (verseIdx: span.verseIdx, wordIdx: span.wordIdx);
    final observedVerses = observed.map((word) => word.verseIdx).toSet();
    final gaps = <Json>[];
    var cursor = 1;
    while (cursor < spans.length) {
      if (spans[cursor - 1].verseIdx == spans[cursor].verseIdx ||
          observedVerses.contains(spans[cursor].verseIdx) ||
          !observed.contains(index(spans[cursor - 1]))) {
        cursor++;
        continue;
      }
      final start = cursor;
      while (cursor < spans.length &&
          !observedVerses.contains(spans[cursor].verseIdx)) {
        cursor++;
      }
      if (cursor == spans.length || !observed.contains(index(spans[cursor])))
        continue;
      final location = _coordinate(index(spans[start]));
      gaps.add({
        'type': 'checker',
        'id': '${location['surah']}:${location['ayah']}:${location['word']}',
        'occurrence': 1,
        'state': 'uncertain',
        'errorClass': 'skipped_passage',
        'location': location,
      });
    }
    return gaps;
  }

  List<Json> _positions(Iterable<WordIndex> words) {
    final ordered = words.toList()
      ..sort((a, b) {
        final verse = a.verseIdx.compareTo(b.verseIdx);
        return verse == 0 ? a.wordIdx.compareTo(b.wordIdx) : verse;
      });
    return [
      for (final coordinate in ordered.map(_coordinate))
        {
          'type': 'position',
          'state': 'locked',
          'completedWord': true,
          'observed': [
            {
              'word': coordinate,
              'span': {'start': coordinate, 'end': coordinate},
            },
          ],
        },
    ];
  }

  Json _coordinate(WordIndex word) {
    final verse = _range!.keyOfVerse(word.verseIdx);
    return {
      'surah': verse.suraIdx,
      'ayah': verse.ayaIdx,
      'word': word.wordIdx + 1,
    };
  }
}
