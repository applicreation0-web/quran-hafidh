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
  bool _memoryEvidenceChanged = false;
  final _nativeSubstitutions = <WordIndex>{};
  final _pendingReports = <String, Json>{};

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
          if (_range == null) throw PlatformException(code: 'closed_take');
          _engine!.onLiveResumed();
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
        final index = (verseIdx: verse, wordIdx: word);
        if (kind != TasmeeErrorKind.normal && mistake?.errorType != 'delete') {
          _liveCandidates.add(index);
        } else if (kind == TasmeeErrorKind.normal &&
            mistake?.errorType == 'replace') {
          _memoryEvidenceChanged = _nativeSubstitutions.add(index) || _memoryEvidenceChanged;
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
        (_liveCandidates.isEmpty && !_memoryEvidenceChanged) ||
        frame.units.isEmpty ||
        (!_memoryEvidenceChanged && listEquals(frame.units, _evaluatedUnits)))
      return const [];
    _memoryEvidenceChanged = false;
    _evaluatedUnits = frame.units;
    final result = await _evaluate(frame);
    // Keep uncorroborated cursor events pending while more audio arrives.
    final credible = _matched(result);
    final accepted = _liveCandidates.where(credible.contains).toList();
    _liveCandidates.removeAll(accepted);
    final events = _positions(accepted.where(_reported.add));
    // Reconcile only words for which a native lexical signal was already
    // surfaced. An alignment covering a word cannot advance the cursor alone.
    final corrected = <WordIndex>{};
    for (final issue in _pendingReports.values) {
      final word = issue['wordIndex'] as WordIndex;
      if (credible.contains(word) && _nativeSubstitutions.contains(word)) {
        corrected.add(word);
      }
    }
    events.addAll(_positions(corrected.where(_reported.add)));
    final reports = _memoryReports(_range!, result, _reported);
    _updateReports(reports, events, _reported);
    return events;
  }

  Future<RecitationResult> _evaluate(LiveRecognitionFrame frame) => _engine!
      .evaluateLive(config: const MuaalemConfig(), range: _range, frame: frame);

  Set<WordIndex> _matched(RecitationResult result) {
    if (!result.hasMatch) return {};
    final range = _range!;
    final disputed = <WordIndex>{};
    for (final error in result.normalErrors) {
      if (error.isWordRepeat || error.uthmaniPos.isEmpty) continue;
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
      final reports = _memoryReports(range, result, matched);
      _updateReports(reports, events, matched, finalizing: true);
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
    _memoryEvidenceChanged = false;
    _nativeSubstitutions.clear();
    _pendingReports.clear();
  }

  String _reportId(String category, Json location) =>
      "$category:${location['surah']}:${location['ayah']}:${location['word']}";

  List<Json> _memoryReports(
    QuranReferenceRange range,
    RecitationResult result,
    Set<WordIndex> observed,
  ) {
    if (!result.hasMatch) return [];
    final reports = _omissions(range, result, observed);
    // Never classify a consonant or a vowel disagreement as an entire word
    // substitution. Require the official tracker and full-unit replacement
    // in the official range alignment, with actual observations on both sides.
    final replacementUnits = <int>{
      for (final error in result.normalErrors)
        if (error.speechErrorType == 'replace' && error.uthmaniPos.isNotEmpty)
          error.uthmaniPos.first,
    };
    final spans = range.wordSpans;
    WordIndex index(QuranRangeWordSpan span) =>
        (verseIdx: span.verseIdx, wordIdx: span.wordIdx);
    if (replacementUnits.isNotEmpty && _nativeSubstitutions.isNotEmpty) {
      for (var i = 1; i + 1 < spans.length; i++) {
        final span = spans[i];
        final word = index(span);
        if (!_nativeSubstitutions.contains(word) || observed.contains(word) ||
            !observed.contains(index(spans[i - 1])) ||
            !observed.contains(index(spans[i + 1]))) continue;
        // A one-unit word cannot distinguish lexical from phonetic replacement.
        if (span.startUnit == span.endUnit) continue;
        var completelyReplaced = true;
        for (var unit = span.startUnit; unit <= span.endUnit; unit++) {
          if (!replacementUnits.contains(unit)) {
            completelyReplaced = false;
            break;
          }
        }
        if (!completelyReplaced) continue;
        final location = _coordinate(word);
        reports.add({
          'type': 'checker',
          'id': _reportId('wrong_word', location),
          'occurrence': 1,
          'state': 'uncertain',
          'errorClass': 'wrong_word',
          'location': location,
          'wordIndex': word,
        });
      }
    }
    // Tagged upstream insertions lose their isWordRepeat flag at withPosition.
    // Without positive evidence of an added *word*, do not report an insertion.
    final locations = {for (final report in reports) jsonEncode(report['location'])};
    for (final skipped in _verseGaps(range, observed)) {
      if (locations.add(jsonEncode(skipped['location']))) reports.add(skipped);
    }
    return reports;
  }

  Json _wireReport(Json issue, [String? state]) => {
    for (final entry in issue.entries)
      if (entry.key != 'wordIndex') entry.key: entry.value,
    if (state != null) 'state': state,
  };

  void _updateReports(List<Json> reports, List<Json> events,
      Set<WordIndex> observed, {bool finalizing = false}) {
    final current = {for (final issue in reports) issue['id'] as String: issue};
    for (final entry in _pendingReports.entries.toList()) {
      if (current.containsKey(entry.key)) continue;
      final word = entry.value['wordIndex'] as WordIndex;
      if (observed.contains(word) || finalizing) {
        events.add(_wireReport(entry.value,
            observed.contains(word) ? 'resolved' : 'withdrawn'));
        _pendingReports.remove(entry.key);
      }
    }
    for (final entry in current.entries) {
      if (_pendingReports[entry.key]?['state'] != entry.value['state']) {
        events.add(_wireReport(entry.value));
      }
      _pendingReports[entry.key] = entry.value;
    }
    if (finalizing) {
      for (var i = 0; i < reports.length; i++) {
        reports[i] = _wireReport(reports[i]);
      }
    }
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
    if (deleted.isEmpty) return [];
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
      final word = index(spans[start]);
      final location = _coordinate(word);
      final category = cursor - start == 1 ? 'omitted_word' : 'skipped_passage';
      reports.add({
        'type': 'checker',
        'id': _reportId(category, location),
        'occurrence': 1,
        'state': 'confirmed',
        'errorClass': category,
        'location': location,
        'wordIndex': word,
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
      final word = index(spans[start]);
      final location = _coordinate(word);
      gaps.add({
        'type': 'checker',
        'id': _reportId('skipped_passage', location),
        'occurrence': 1,
        'state': 'uncertain',
        'errorClass': 'skipped_passage',
        'location': location,
        'wordIndex': word,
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
