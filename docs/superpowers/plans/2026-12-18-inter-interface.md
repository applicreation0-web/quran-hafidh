# Inter interface implementation plan
> Uses test-first changes and runtime verification on the isolated Code 76 candidate.

**Goal:** adopt the approved variant C offline for interface text. Retain the Arabic text, Arabic surah titles, reader artwork, visual identity, and review behavior.

- [ ] Pin Inter in the shared Android theme/typeface and prove both weights and FR/EN/WO glyph coverage; Arabic uses Android’s existing fallback, and QCF art is never restyled.
- [ ] Use Inter for the reader folio number and correction controls outside the artwork, without browser requests or changes to geometry.
- [ ] Test Home, Settings, Parcours, Reader and Correction in the three locales. Check wrapping, tap targets, portraits and narrow phone landscape. BOOX emulator is not a physical BOOX.
- [ ] Send actual private screenshots before any APK release. Keep the existing download and avoid changes to engines, settings rules or Hifz progression.
