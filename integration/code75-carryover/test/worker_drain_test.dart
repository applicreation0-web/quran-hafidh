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
}
