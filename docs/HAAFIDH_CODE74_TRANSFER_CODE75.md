# Haafidh 2.1.0 — passage de relais code 74 → code 75

Date : 15 décembre 2026. **Sources et contrats seulement : aucun APK, aucune signature, aucune fusion avec le code 75.**

## État de référence
- Branche : fix/haafidh-210-code74-native-coherence
- Base antérieure aux corrections ergonomiques : bf641ae8bec4af958de378b22a567f566766a0eb.
- Première intégration : cb1386f2fee846046abc53b2ac220cd2b2a8ec8d.
- Qualification par page et vérifications neutres : c22cfc4fcac5f34a8ebfe30f75c2d6dd4813133f.
- Familles sélectionnables et garde relecture : 74aa683a51c6f0f44440b9e39911e98f2ad3cb76.
- Omissions localisées et fragilités : 83cb666c57f8b03a0131733593ee1d0abeee372b.
- Campagne 49585032115 : compilation réussie ; 1116 tests JVM, 3 échecs de gardes textuelles historiques, 1 ignoré ; Android non exécuté. Les nouveaux tests et correctifs du présent commit ne sont pas encore qualifiés. Ne pas traiter les commits comme un ensemble automatiquement validé.

## Contrats à partager, sans dépendance au choix architectural du 75
1. Diagnostic : une seule qualification fiable pour compteur/frise/surlignage/explication. Registre indépendant de catégories activées. Profil initial : omission, substitution de consonne, voyelle courte. Aucune catégorie tajwid supplémentaire activable avant qualification native. Aucun changement de modèle ni de seuil décidé ici.
2. Mot non reconnu : état de vérification distinct, révélé et encadré en neutre, jamais une faute confirmée, jamais comptabilisé dans les fragilités. Pas de diagnostic inventé. Un arrêt partiel volontaire n'impose pas de traiter la queue de mots non récitée. Le feuilletage explicite constitue une demande de bilan de page ; absence de résultat vocal n'est pas réussite.
3. Révision active : bilan automatique en fin de page, ou demande manuelle si la dernière reconnaissance manque ; feuilletage exclusivement manuel, passage bloqué jusqu'au traitement des éléments ; sortie et secours technique explicites. Le micro principal doit être arrêté pendant le bilan ; reprise sur la nouvelle page après geste manuel. Ne pas inventer d'événement de reconnaissance.
4. Correction : écoute Husary facultative ; relecture vocale d'abord ; validation automatique si acceptation native ; coche seulement après tentative infructueuse ou indisponibilité technique. Silence seul non suffisant. IMPORTANT : le pont officiel utilise retryWords seulement si fromAyah == toAyah. La reconnaissance corrective doit donc cibler un seul verset, même si l'écoute de référence est plus large. Un mot validé n'efface pas un passage entier.
5. Fragilités : deux rappels masqués validés lors de deux séances actives ultérieures distinctes pour les fautes confirmées sélectionnées, pas pour l'incertitude. Ne pas mélanger le registre natif et la file historique, ne pas toucher aux crédits Hifz.

## Fichiers à comparer (pas de cherry-pick aveugle)
Sous hifz-app/src/main/java/com/quransafeguard/hifz/preview :
- NativeRecitation.java, VoiceCorrectionLevel.java, VoiceFaultProfile.java : données, classification et grille.
- VoicePageReviewPolicy.java, VoiceQuickReview.java : règles et parcours correctif.
- ActiveVoicePassage.java, ActiveVoiceController.java, HifzSessionActivity.java : portée, synchronisation, gestes et cycle de vie.
- NativeFragilitySchedule.java, ActiveReviewCorrectionStore.java, RecitationJournalStore.java, HifzBackup.java : persistance et rappels.
- alheekma-android/main.dart : pont, pas le moteur officiel ; transmission de présence d'unités natives non silencieuses.
- Tests : NativeRecitationTest, VoiceCorrectionLevelTest, VoicePageReviewPolicyTest, NativeFragilityScheduleTest, HeekmaFinalReviewContractTest, HeekmaReviewNavigationTest. Les tests de source ne démontrent ni la qualité acoustique ni le rendu Android.

## Conditions avant adoption du 75
Comparer les architectures et réutiliser les contrats et cas de test. Vérifier en particulier le dernier mot absent, la pause volontaire, la frontière de sourate et de page, le silence, les omissions multiples, les refus répétés, l'échec du micro, la lecture audio de référence, la restauration après veille, la cohérence des repères, la page sans faute, et les rappels sur deux séances distinctes. La vérification exhaustive décrite ci-dessous démontre que le corpus physique QCF v2 ne coupe aucun verset entre pages. Un changement de sourate dans une page doit rester dans une seule capture officielle. La tolérance aux accents n'a fait l'objet d'aucune nouvelle instruction de développement. La fidélité BOOX et les performances réelles sur voix d'apprenants restent des critères de réception.

## Addendum vérifié — frontières physiques QCF v2, 15 décembre 2026

- Audit des quatre fichiers word-boxes du corpus exact : 604 pages, 6 236 versets, 77 432 mots, zéro verset présent sur plusieurs pages. Contrôle indépendant de reader109/geometry.json : même conclusion, 54 pages multi-sourates. Le verset 2:282 est intégralement sur la page 48. Exemples multi-sourates : pages 106 (4/5), 221 (10/11), 604 (112/113/114).
- Le code officiel Hikma épinglé à a292b6da4e74e6c1f7d8093b08b3c423a74d7c69, tasmee_ctrl.dart lignes 275–305, appelle déjà TasmeeReferenceStore.buildRange avec les versets ordonnés d'une page, sans restriction de sourate. QuranPhonemeReference.getRange (457–465) utilise les clés dans cet ordre. Il ne faut donc ni découper les unités acoustiques ni redémarrer le micro à chaque sourate.
- Code 74 : VoiceSegmentPlan.atPage construit la liste contiguë exacte, s'arrête au folio ou à un trou de parcours ; ActiveVoicePassage transmet pageVerses ; l'adaptateur Dart appelle la même API native. Les appels historiques et les relectures d'un seul verset sont inchangés. Le code 75 doit adopter ce contrat, pas fusionner à l'aveugle. Une édition de Mushaf différente qui coupe un verset doit échouer explicitement à la validation de ce contrat, et être étudiée séparément.
- Tests ajoutés : 604 pages et 54 transitions multi-sourates, 6 236 versets et 77 432 mots, refus de trous/wrap, transport ordonné de plusieurs sourates. La réception vocale avec Basmala et passage multi-sourates reste indispensable ; le succès des tests de géométrie ne la remplace pas.
