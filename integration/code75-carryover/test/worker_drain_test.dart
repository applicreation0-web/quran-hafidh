import 'package:flutter_test/flutter_test.dart';
import 'package:quran_tarteel/scoring.dart';

void main() {
  test('worker drain follows final native words and handles empty final input', () async {
    final repo = QuranRepository.fromJsonString('{"1:1":[{"p":"بiس"},{"p":"مaa","r":[{"id":1}],"c":[0,1,1]}],"1:2":[{"p":"لaهu"}]}');
    final scorer = QuranScorer(repository: repo);
    await scorer.initialize();
    final events = <IsolateEvent>[];
    final sub = scorer.carryoverEvents.listen(events.add);
    try {
      scorer.setTargetSurah(1);
      final done = scorer.carryoverEvents.firstWhere(
        (event) => event is CarryoverDrainedEvent && event.id == 1);
      scorer.feedTranscript(const TranscriptionResult(
        text: 'بiس مaa لaهu',
        isFinal: true,
        tokens: ['ب','i','س','|','م','a','a','|','ل','a','ه','u'],
        timestamps: [.10,.16,.24,.28,.36,.42,.48,.72,.80,.86,.94,1.00],
        durations: [.06,.04,.06,.02,.06,.04,.04,.02,.06,.04,.06,.04],
        streamEpoch: 1,
      ));
      scorer.requestCarryoverDrain(1);
      await done.timeout(const Duration(seconds: 5));
      expect(events.whereType<IsolateErrorEvent>(), isEmpty);
      final words = events.whereType<WordMatchedEvent>().toList();
      expect(words.length, 3);
      expect(words.last.ayah, 2);
      expect(words.last.wordInAyah, 0);
      expect(events.last, isA<CarryoverDrainedEvent>());
      final emptyDone = scorer.carryoverEvents.firstWhere(
        (event) => event is CarryoverDrainedEvent && event.id == 2);
      scorer.feedTranscript(const TranscriptionResult(text: '', isFinal: true));
      scorer.requestCarryoverDrain(2);
      await emptyDone.timeout(const Duration(seconds: 5));
      expect(events.whereType<WordMatchedEvent>().length, 3);
    } finally {
      await sub.cancel();
      scorer.dispose();
    }
  });

  test('a terminal native replay stops at the passage, not the next ayah', () async {
    final repo = QuranRepository.fromJsonString(
      '{"1:1":[{"p":"شaيءiن"},{"p":"عaلiiم"}],"1:2":[{"p":"وaءiذ"}]}',
    );

    Future<List<WordMatchedEvent>> score(String spoken, {int? end}) async {
      final scorer = QuranScorer(
        repository: repo,
        isTajweed: true,
        config: const TrackerConfig(enableAutoReanchor: false),
      );
      await scorer.initialize();
      final words = <WordMatchedEvent>[];
      final sub = scorer.carryoverEvents.listen((event) {
        if (event is WordMatchedEvent) words.add(event);
      });
      try {
        scorer.setTargetSurah(1, carryoverEndExclusive: end);
        final drained = scorer.carryoverEvents.firstWhere(
          (event) => event is CarryoverDrainedEvent && event.id == 1,
        );
        final tokens = spoken.split('');
        scorer.feedTranscript(TranscriptionResult(
          text: spoken,
          isFinal: true,
          tokens: tokens,
          timestamps: List.generate(tokens.length, (i) => (i + 1) * .07),
          durations: List.filled(tokens.length, .07),
          streamEpoch: 1,
        ));
        scorer.requestCarryoverDrain(1);
        final boundary = await drained.timeout(const Duration(seconds: 5))
            as CarryoverDrainedEvent;
        if (spoken == 'عaلiiم' && end == null) {
          // Native cursor is authoritative even when no word event was emitted.
          expect(boundary.surah, 1);
          expect(boundary.cursor, 0);
          expect(boundary.isFinal, isTrue);
          expect(boundary.suffixStartSeconds, .07);
        }
        if (spoken == 'عaلiiم' && end == 2) {
          expect(boundary.cursor, 2);
          expect(boundary.suffixStartSeconds, null);
        }
        return words;
      } finally {
        await sub.cancel();
        scorer.dispose();
      }
    }

    expect(await score('عaلiiم'), isEmpty);
    final terminal = await score('عaلiiم', end: 2);
    expect(terminal, hasLength(2));
    expect(terminal.first.wordInAyah, 0);
    expect(terminal.first.verdict, WordEvaluationVerdict.skipped);
    expect(terminal.last.wordInAyah, 1);
    expect(terminal.last.isRight, isTrue);
    expect(terminal.map((word) => word.ayah), everyElement(1));
    // The following tests model native reference shapes, not a particular page.
    final uninterrupted = await score('شaيءiن|عaلiiم', end: 2);
    expect(uninterrupted.where((word) => word.isRight)
        .map((word) => word.wordInAyah), orderedEquals([0, 1]));
    final omittedLast = await score('شaيءiن', end: 2);
    expect(omittedLast.any((word) => word.wordInAyah == 0 && word.isRight), isTrue);
    expect(omittedLast.any((word) => word.wordInAyah == 1), isFalse);
    expect(await score('تaتaح', end: 2), isEmpty);
    expect(await score('', end: 2), isEmpty);

    // Ending at an actual Surah boundary is unchanged by an explicit full
    // reference, and a word from the next part must never escape a cut.
    final whole = await score('شaيءiن|عaلiiم|وaءiذ');
    final explicitWhole = await score('شaيءiن|عaلiiم|وaءiذ', end: 3);
    String identity(WordMatchedEvent word) =>
        '${word.ayah}:${word.wordInAyah}:${word.verdict.name}';
    expect(explicitWhole.map(identity), orderedEquals(whole.map(identity)));
    expect(whole.any((word) => word.ayah == 2 && word.isRight), isTrue);
    final bounded = await score('شaيءiن|عaلiiم|وaءiذ', end: 2);
    expect(bounded.any((word) => word.ayah == 2), isFalse);
    expect(bounded.any((word) => word.ayah == 1 && word.wordInAyah == 1 &&
        word.isRight), isTrue);
  });
}
