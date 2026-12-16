import 'dart:convert';
import 'dart:io';

import 'package:flutter_test/flutter_test.dart';

import '../lib/qcf_word_coordinates.dart';

void main() {
  test('all QCF v2 pages agree with the exact staged Tarteel reference', () {
    final rawReference =
        jsonDecode(
              File(
                '.upstream-quran-tarteel/assets/words_phonemes.json',
              ).readAsStringSync(),
            )
            as Map<String, dynamic>;
    final qcf = Directory(
      '../../hifz-app/src/main/word-source/quran-ws-v1.1.2',
    );
    final writtenWordsByVerse = <String, int>{};
    final pages = <int>{};
    var mixedPages = 0;
    for (final file in qcf.listSync().whereType<File>()) {
      if (!file.uri.pathSegments.last.startsWith('word-boxes-')) continue;
      final chunk = jsonDecode(file.readAsStringSync()) as Map<String, dynamic>;
      for (final entry in (chunk['pages'] as Map<String, dynamic>).entries) {
        expect(pages.add(int.parse(entry.key)), isTrue);
        final surahs = <String>{};
        for (final word in entry.value as List<dynamic>) {
          final parts = ((word as List<dynamic>).first as String).split(':');
          final verse = '${parts[0]}:${parts[1]}';
          final index = (writtenWordsByVerse[verse] ?? 0) + 1;
          expect(int.parse(parts[2]), index, reason: verse);
          writtenWordsByVerse[verse] = index;
          surahs.add(parts[0]);
        }
        if (surahs.length > 1) mixedPages++;
      }
    }

    expect(pages, {for (var page = 1; page <= 604; page++) page});
    expect(mixedPages, 54);
    expect(writtenWordsByVerse.keys, unorderedEquals(rawReference.keys));
    expect(writtenWordsByVerse.length, 6236);
    expect(writtenWordsByVerse.values.reduce((a, b) => a + b), 77432);

    for (final entry in writtenWordsByVerse.entries) {
      final parts = entry.key.split(':').map(int.parse).toList();
      final mapping = QcfWordCoordinates(
        surah: parts[0],
        ayah: parts[1],
        writtenWords: entry.value,
        sourceGroups: (rawReference[entry.key] as List<dynamic>).length,
      );
      final mapped = {
        for (var index = 0; index < mapping.sourceGroups; index++)
          mapping.qcfWordFor(index),
      };
      expect(mapped, {for (var i = 1; i <= entry.value; i++) i});
      for (var word = 1; word <= entry.value; word++) {
        expect(mapping.qcfWordFor(mapping.firstSourceIndexFor(word)), word);
      }
    }
  });

  test('15:7 preserves the two native groups and rejects drift', () {
    final mapping = QcfWordCoordinates(
      surah: 15,
      ayah: 7,
      writtenWords: 7,
      sourceGroups: 8,
    );
    expect(mapping.qcfWordFor(0), 1);
    expect(mapping.qcfWordFor(1), 1);
    expect(mapping.qcfWordFor(2), 2);
    expect(mapping.firstSourceIndexFor(2), 2);
    expect(
      () => QcfWordCoordinates(
        surah: 15,
        ayah: 7,
        writtenWords: 7,
        sourceGroups: 7,
      ),
      throwsFormatException,
    );
    expect(
      () => QcfWordCoordinates(
        surah: 2,
        ayah: 1,
        writtenWords: 1,
        sourceGroups: 3,
      ),
      throwsFormatException,
    );
  });
}
