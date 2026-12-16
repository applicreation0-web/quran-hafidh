/// Converts between Quran Tarteel's reference groups and QCF v2's written words.
/// The pinned references agree on the count of every verse except 15:7, where
/// the first written word is split into two upstream groups (law and mā).
final class QcfWordCoordinates {
  QcfWordCoordinates({
    required this.surah,
    required this.ayah,
    required this.writtenWords,
    required this.sourceGroups,
  }) {
    final extra = _splitFirstWord ? 1 : 0;
    if (surah < 1 ||
        surah > 114 ||
        ayah < 1 ||
        writtenWords < 1 ||
        sourceGroups != writtenWords + extra ||
        (_splitFirstWord && writtenWords != 7)) {
      throw FormatException(
        'Unverified Quran coordinates at $surah:$ayah '
        '($writtenWords QCF words, $sourceGroups source groups)',
      );
    }
  }

  final int surah;
  final int ayah;
  final int writtenWords;
  final int sourceGroups;

  bool get _splitFirstWord => surah == 15 && ayah == 7;

  int qcfWordFor(int sourceIndex) {
    RangeError.checkValueInInterval(sourceIndex, 0, sourceGroups - 1);
    if (_splitFirstWord && sourceIndex > 0) return sourceIndex;
    return sourceIndex + 1;
  }

  int firstSourceIndexFor(int qcfWord) {
    RangeError.checkValueInInterval(qcfWord, 1, writtenWords);
    if (_splitFirstWord && qcfWord > 1) return qcfWord;
    return qcfWord - 1;
  }
}
