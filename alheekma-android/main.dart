// Adapter only. Recognition, alignment, and error detection are Quran Library.
import 'dart:convert';
import 'dart:typed_data';

import 'package:flutter/services.dart';
import 'package:flutter/widgets.dart';
import 'package:quran_library/src/tasmee/core/services/tasmee_reference_store.dart';
import 'package:quran_library/src/tasmee/engine/live_recitation_engine.dart';
import 'package:quran_library/src/tasmee/engine/final_reconciliation.dart';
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
  bool _busy = false;
  final _completedWords = <WordIndex>{};
  final _nativeEvents = <Json>[];
  final _reported = <WordIndex>{};
  final _nativeSubstitutions = <WordIndex>{};
  final _nativeDeletedWords = <WordIndex>{};
  final _nativeInsertionAnchors = <WordIndex>{};
  final _nativeWholeWordDisputes = <WordIndex>{};
  final _framePhoneticReplacements = <WordIndex, int>{};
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
    _completedWords.clear();
    _nativeEvents.clear();
    _reported.clear();
    engine.startLive(
      range: range,
      onRangeWord: (verse, word) => _nativeEvents.add({
        'event': 'current',
        'location': _coordinate((verseIdx: verse, wordIdx: word)),
      }),
      onWordDone: (verse, word, kind, mistake) {
        final index = (verseIdx: verse, wordIdx: word);
        _nativeEvents.add({
          'event': 'completed',
          'location': _coordinate(index),
          'kind': kind.name,
          if (mistake != null) ...{
            'operation': mistake.errorType,
            'wrongUnits': mistake.wrongUnits,
            'expectedSymbol': mistake.expectedSymbol,
            'predictedSymbol': mistake.predictedSymbol,
          },
        });
        // Preserve the native deletion verdict even when its category is
        // tajweed. It is not evidence of a completed reference word.
        if (mistake?.errorType == 'delete') {
          _nativeDeletedWords.add(index);
        }
        if (mistake?.errorType == 'insert') {
          _nativeInsertionAnchors.add(index);
        }
        if (kind != TasmeeErrorKind.correct &&
            kind != TasmeeErrorKind.normal && mistake?.errorType == 'replace') {
          _framePhoneticReplacements[index] = mistake!.wrongUnits;
        }
        if (kind == TasmeeErrorKind.correct) {
          _nativeWholeWordDisputes.remove(index);
          _framePhoneticReplacements.remove(index);
        }
        // The official callback is completion evidence. The learner's mask
        // still excludes lexical disputes and deletions.
        if (kind != TasmeeErrorKind.normal && mistake?.errorType != 'delete') {
          _nativeDeletedWords.remove(index);
          _completedWords.add(index);
        } else if (kind == TasmeeErrorKind.normal &&
            mistake?.errorType == 'replace') {
          _nativeSubstitutions.add(index);
        }
      },
    );
  }

  Future<List<Json>> _frame(Uint8List bytes) async {
    if (_range == null ||
        bytes.isEmpty ||
        bytes.length > 262144 ||
        bytes.length.isOdd) {
      throw PlatformException(code: 'invalid_pcm');
    }
    final pcm = ByteData.sublistView(bytes);
    final samples = Float32List(bytes.length ~/ 2);
    for (var i = 0; i < samples.length; i++) {
      samples[i] = pcm.getInt16(i * 2, Endian.little) / 32768;
    }
    final compute = Stopwatch()..start();
    _engine!.feedPcm(samples);
    compute.stop();
    // Native completion can be emitted for an entire skipped verse. A
    // phonetic replacement at its first word is not sufficient lexical
    // evidence when every other word in that verse was explicitly deleted
    // in the native tracker and the whole candidate is disputed. Hold only
    // that ambiguous candidate, not ordinary isolated phonetic errors.
    if (_framePhoneticReplacements.isNotEmpty) {
      final spans = _range!.wordSpans;
      for (final entry in _framePhoneticReplacements.entries) {
        final word = entry.key;
        if (!_completedWords.contains(word) || _reported.contains(word)) continue;
        final verse = spans.where((span) => span.verseIdx == word.verseIdx);
        final target = verse.where((span) => span.wordIdx == word.wordIdx);
        if (target.isEmpty) continue;
        final span = target.first;
        if (entry.value < span.endUnit - span.startUnit + 1) continue;
        final others = verse.where((span) => span.wordIdx != word.wordIdx);
        if (others.isNotEmpty && others.every((span) =>
            _nativeDeletedWords.contains((verseIdx: span.verseIdx,
                wordIdx: span.wordIdx)))) {
          _completedWords.remove(word);
          _nativeWholeWordDisputes.add(word);
        }
      }
      _framePhoneticReplacements.clear();
    }
    final events = _positions(_completedWords.where(_reported.add));
    _completedWords.clear();
    // Restore the live counter for bounded verse omissions using only native
    // deletion callbacks and actual observed words. No evaluateLive call,
    // no inferred fault from an unrecognised gap, and no confirmed verdict.
    if (events.isNotEmpty && _nativeDeletedWords.isNotEmpty) {
      final provisional = _verseGaps(_range!, _reported,
          requireNativeDeletion: true);
      _updateReports(provisional, events, _reported);
    }
    if (_nativeEvents.isNotEmpty) {
      events.insert(0, {
        'type': 'native_words',
        'decodeUs': compute.elapsedMicroseconds,
        'words': _nativeEvents.toList(),
      });
      _nativeEvents.clear();
    }
    return events;
  }

  Future<RecitationResult> _evaluate(LiveRecognitionFrame frame) => _engine!
      .evaluateLive(config: const MuaalemConfig(), range: _range, frame: frame);

  Set<WordIndex> _matched(RecitationResult result) {
    if (!result.hasMatch) return {};
    final range = _range!;
    final disputed = <WordIndex>{};
    for (final error in result.normalErrors) {
      // An insertion's reference position is only an anchor. It does not
      // establish that the anchored reference word was mispronounced.
      // Upstream withPosition also drops isWordRepeat in range mode.
      // Keep the native error for diagnosis; only lexical deletions or
      // replacements dispute the aligned word itself.
      if (error.isWordRepeat ||
          error.speechErrorType == 'insert' ||
          error.uthmaniPos.isEmpty) continue;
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
      // Preserve the official final verdicts separately from Hifz display
      // policy. Neither raw native diagnostics nor phonemes become journal data.
      final verseIndices = {
        for (var i = 0; i < range.verses.length; i++) range.keyOfVerse(i): i,
      };
      final refs = <String, WordIndex>{};
      String keyOf(int verse, int word) {
        final key = '$verse:$word';
        refs[key] = (verseIdx: verse, wordIdx: word);
        return key;
      }

      final native = result.hasMatch
          ? reconcileFinalWordVerdicts(
              coveredSpans: result.matchedWordSpans,
              errors: result.errors,
              verseIndexOf: (surah, ayah) =>
                  verseIndices[(suraIdx: surah, ayaIdx: ayah)] ?? -1,
              keyOf: keyOf,
            )
          : <String, FinalWordVerdict>{};
      final credible = _matched(result);
      final nativeCovered = <WordIndex>{...result.matchedWordSpans};
      final observed = _reported.where(credible.contains).toSet();
      final lexicalReports = _memoryReports(range, result, observed);
      // A report's location is its first omitted word, not the entire span.
      // Only independently evidenced deletions may fence every affected word.
      // A provisional verse gap must not erase observations on its own.
      final fenced = <WordIndex>{
        for (final issue in lexicalReports)
          if (issue['state'] == 'confirmed' &&
              (issue['errorClass'] == 'omitted_word' ||
                  issue['errorClass'] == 'skipped_passage'))
            ...(issue['omittedWordIndexes'] as List<WordIndex>),
      };
      final observedBounds = <int, ({int first, int last})>{};
      for (final word in observed) {
        final old = observedBounds[word.verseIdx];
        observedBounds[word.verseIdx] = (
          first: old == null || word.wordIdx < old.first
              ? word.wordIdx
              : old.first,
          last: old == null || word.wordIdx > old.last
              ? word.wordIdx
              : old.last,
        );
      }
      final nativeCorrect = <WordIndex>{
        for (final entry in native.entries)
          if (entry.value.correct && refs.containsKey(entry.key))
            refs[entry.key]!,
      };
      final lastWords = <int, int>{
        for (final span in range.wordSpans) span.verseIdx: span.wordIdx,
      };
      final upgraded = credible.where((word) {
        final bound = observedBounds[word.verseIdx];
        if (_reported.contains(word) || !nativeCovered.contains(word) ||
            fenced.contains(word) || bound == null) return false;
        if (word.wordIdx > bound.first && word.wordIdx < bound.last) {
          return true;
        }
        // A verse-final word has no right neighbour. Only recover it when
        // the native final verdict is correct, the live tracker specifically
        // disputed this word with an insertion anchor (not a deletion or
        // substitution), and its immediately preceding word was observed.
        // Never infer the end of an unfinished recitation from an interval.
        return word.wordIdx == lastWords[word.verseIdx] &&
            nativeCorrect.contains(word) &&
            _nativeInsertionAnchors.contains(word) &&
            !_nativeDeletedWords.contains(word) &&
            !_nativeSubstitutions.contains(word) &&
            observed.contains((verseIdx: word.verseIdx,
                wordIdx: word.wordIdx - 1));
      }).toSet();
      final matched = {..._reported, ...upgraded}..removeAll(fenced);
      final events = _positions(upgraded);
      final removed = _reported.where(fenced.contains).toList();
      if (removed.isNotEmpty) {
        events.add({
          'type': 'position',
          'state': 'locked',
          'withdrawn': removed.map(_coordinate).toList(),
        });
      }
      events.add({
        'type': 'native_final',
        'available': result.hasMatch,
        // Diagnostics only: preserve the exact native evidence before Hifz
        // classification. ActiveVoiceController does not journal this event.
        'errors': [
          for (final error in result.errors)
            {
              'errorType': error.errorType,
              'speechErrorType': error.speechErrorType,
              'surah': error.suraIdx,
              'ayah': error.ayaIdx,
              'wordIdx0': error.wordIdx,
              'uthmaniPos': error.uthmaniPos,
              'phPos': error.phPos,
              'expectedPh': error.expectedPh,
              'predictedPh': error.predictedPh,
              'expectedLen': error.expectedLen,
              'predictedLen': error.predictedLen,
              'nativeRepeatFlag': error.isWordRepeat,
            },
        ],
        'words': [
          for (final entry in native.entries)
            {
              'location': _coordinate(refs[entry.key]!),
              'correct': entry.value.correct,
              'kind': entry.value.errorKind?.name,
            },
        ],
      });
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
    _completedWords.clear();
    _nativeEvents.clear();
    _reported.clear();
    _nativeSubstitutions.clear();
    _nativeDeletedWords.clear();
    _nativeInsertionAnchors.clear();
    _nativeWholeWordDisputes.clear();
    _framePhoneticReplacements.clear();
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
        if (!_nativeSubstitutions.contains(word) ||
            observed.contains(word) ||
            !observed.contains(index(spans[i - 1])) ||
            !observed.contains(index(spans[i + 1])))
          continue;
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
          // Preserve the same two actual observations used to admit this
          // uncertain lexical report, including at a folio boundary.
          'before': _coordinate(index(spans[i - 1])),
          'after': _coordinate(index(spans[i + 1])),
        });
      }
    }
    // Tagged upstream insertions lose their isWordRepeat flag at withPosition.
    // Without positive evidence of an added *word*, do not report an insertion.
    final locations = {
      for (final report in reports) jsonEncode(report['location']),
    };
    for (final skipped in _verseGaps(range, observed)) {
      if (locations.add(jsonEncode(skipped['location']))) reports.add(skipped);
    }
    return reports;
  }

  Json _wireReport(Json issue, [String? state]) => {
    for (final entry in issue.entries)
      if (entry.key != 'wordIndex' && entry.key != 'omittedWordIndexes')
        entry.key: entry.value,
    if (state != null) 'state': state,
  };

  void _updateReports(
    List<Json> reports,
    List<Json> events,
    Set<WordIndex> observed, {
    bool finalizing = false,
  }) {
    final current = {for (final issue in reports) issue['id'] as String: issue};
    for (final entry in _pendingReports.entries.toList()) {
      if (current.containsKey(entry.key)) continue;
      final word = entry.value['wordIndex'] as WordIndex;
      if (observed.contains(word) || finalizing) {
        events.add(
          _wireReport(
            entry.value,
            observed.contains(word) ? 'resolved' : 'withdrawn',
          ),
        );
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
        'omittedWordIndexes': [
          for (var i = start; i < cursor; i++) index(spans[i]),
        ],
        'before': _coordinate(index(spans[start - 1])),
        'after': _coordinate(index(spans[cursor])),
      });
    }
    return reports;
  }

  List<Json> _verseGaps(QuranReferenceRange range, Set<WordIndex> observed,
      {bool requireNativeDeletion = false}) {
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
      if (requireNativeDeletion &&
          spans.sublist(start, cursor).any(
              (span) => !_nativeDeletedWords.contains(index(span)) &&
                  !_nativeWholeWordDisputes.contains(index(span)))) {
        continue;
      }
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
        'before': _coordinate(index(spans[start - 1])),
        'after': _coordinate(index(spans[cursor])),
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
