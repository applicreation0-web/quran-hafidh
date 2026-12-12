# Décision de reprise B pure — 12 décembre 2026
**Ce mandat remplace les choix d'intégration de la première version B ci-dessous.**
Deux méthodes actives uniquement : A (référence sauvegardée, aucune modification) et B (transplantation du bloc fonctionnel officiel). B+ est retirée du développement : les trois branches audit conservent l'historique mais leurs workflows de réception ont été supprimés. Ne pas fusionner B+ dans B. La campagne 10 réussie reste une preuve historique de B+, pas une qualification de B pure.

## Architecture impérative
Al-Heekma fournit la capture via record, le moteur, la session RecitationSession, le suivi, la réacquisition et la réconciliation finale officiels. Haafidh conserve son Mushaf QCF, ses masques, ses trois modes, son ergonomie, son audio Hussary, son bilan, ses commandes et son Parcours Hifz. Le connecteur ne transporte que commandes, coordonnées, états et résultats; aucun PCM de production ne passe par une file Java/Flutter; aucun second microphone, double évaluation, filtre acoustique ou seuil personnalisé.

## Point exact de reprise
- A: 3e9ac3af94860204d647903caa6a588d50897538, campagne 7. 
- Sauvegarde B antérieure: backup/haafidh-210-B-original-20261212-7dc8b68 (7dc8b68deda4303b0d24e425893c2900997b234e).
- Branche unique B: work/haafidh-210-heekma-native-parity. La réception automatique est temporairement suspendue, pour éviter de qualifier un raccordement incomplet.
- b979161: native_session_port.dart délègue initialisation offline, début, pause, reprise et fin aux API officielles. Aucun algorithme de reconnaissance réécrit.
- 84faeb6: script de staging copie ce port et ajoute les versions de dépendances relevées dans le lockfile de l'application publique a89ce8df194235475ac864d6927239b4db301ab8 (record 7.2.0, record_android 2.3.0, sherpa 2.0.4, etc.). Les sources officielles restent épinglées à a292b6da4e74e6c1f7d8093b08b3c423a74d7c69. La version exacte installée sur le téléphone n'est pas confirmée.
- Le port n'est pas encore raccordé au runtime Android. Il ne faut pas présenter l'APK existant comme B pure.

## Raccordement B pure — état après intervention chat
- 8c4af6a : production `start` appelle NativeSessionPort; `pause`, `resume`, `end` appellent la session officielle; `startFixture` seul conserve le banc PCM historique. Les verdicts natifs finaux sont la source de la projection finale de production. La classification mémoire existante reste une adaptation de présentation à vérifier ultérieurement.
- 1a53f0e / b5a2df4 / 6b83231 : canal Android, callbacks natifs, attachement Activity et plugin record. b988e08 : exclusion d'un deuxième propriétaire du microphone et livraison des événements précédant l'ACK start.
- 923a28f : le runtime B ne passe plus par startRecording, AudioRecord Java ni frames.poll; pause/reprise/stop sont des commandes officielles. La branche A n'est pas modifiée.
- 2f70d73 : métadonnées de session et checkpoints sans PCM historique. **Le replay de sa propre voix n'est pas fourni par l'API live officielle actuelle**; aucun fichier audio factice ni second enregistreur. Contrôler les écrans d'historique ultérieurement. Hussary reste inchangé.
- 7536cfc / 8589c50 / 0555a62 / d0d73f7 : tests historiques par injection séparée, nouveau test de session microphone réelle sur émulateur et contrat source actualisé.
- Limites : les callbacks publics de RecitationSession et la réconciliation officielle sont utilisés; TasmeeCtrl complet (notamment la logique spécifique du correcteur interactif) n'est pas embarqué. Ne pas affirmer une parité intégrale avant essai comparatif. La version exacte de l'application sur le téléphone n'est pas connue. Aucun contrôle physique ni qualification d'ergonomie encore réalisés.
- Reprendre sur cette branche, et non B+. Une seule réception consolidée pour vérifier compilation, dépendances, APK, JVM, injection PCM historique et chemin microphone natif. Les échecs doivent être attribués au bon chemin, sans ajustement du moteur.

## Raccordement restant (ordre imposé, mandat initial — voir état ci-dessus)
1. Connecter la session officielle via le canal Flutter existant. Vérifier la disponibilité du plugin record et son attachement Activity/lifecycle; autorisation micro conservée côté Haafidh. Aucun nouveau moteur.
2. Supprimer la capture Java de production et la file PCM pour B uniquement; garder A et le banc PCM de test indépendants. Un seul propriétaire de la capture. Les boutons et la mise en veille appellent pauseLive/resumeLive/stopLive, avec état confirmé, pas de reprise automatique.
3. Transmettre onWordDone et onRangeWord natifs sans filtrage de reconnaissance. Utiliser reconcileFinalWordVerdicts officiel comme source de vérité. Reprendre les mécanismes du contrôleur TasmeeCtrl effectivement nécessaires au suivi, sans embarquer son écran ni substituer des heuristiques. La conversion des coordonnées et le choix des masques relèvent uniquement de l'interface Haafidh. Ne pas assimiler un statut d'erreur natif à une faute certaine de mémorisation.
4. Vérifier le fonctionnement multipage, fin explicite du parcours, état de session, journal et correcteur; l'enregistrement PCM historique ne peut pas justifier un second microphone. Si la conservation audio exige une adaptation, vérifier d'abord une API officielle; documenter toute incompatibilité réelle plutôt que reconstruire un enregistreur.
5. Une seule campagne de réception consolidée après raccordement complet, puis comparer B et Al-Heekma original sur le même appareil. Laisser B+ inactive. Aucun changement de l'ergonomie ni de Haafidh 2.0.0. Pas de fusion production avant réception.

---

# Al-Heekma · essai de parité du parcours natif

Branche B à partir de `3e9ac3af94860204d647903caa6a588d50897538`. Le chantier A est conservé sur `work/haafidh-210-heekma-plugin-reception` et le gel sur `backup/haafidh-210-heekma-adapter-20261212-3e9ac3a`. Paquet B `com.quransafeguard.hifz.alheekmaparity`, paquet A `com.quransafeguard.hifz.alheekmatest`.

## Référence et écarts d'intégration

| Élément | Application de référence source | A | B |
| --- | --- | --- | --- |
| Identité | alheekmahlib/alquranalkareem `a89ce8df194235475ac864d6927239b4db301ab8`, 5.6.1+136. L'APK utilisé par le récitant n'a pas été identifié. | Quran Library 5.2.0 `a292b6da4e74e6c1f7d8093b08b3c423a74d7c69` | Même révision que A pour comparer les chaînes d'intégration. La référence source déclare une dépendance par chemin local vers Quran Library 5.2.0. |
| Modèle | Modèle réellement installé sur l'appareil de référence à vérifier. | Zipformer v3.1 INT8 avec empreintes du paquet vérifiées. | Même modèle et mêmes ressources épinglés que A. |
| Runtime | Sherpa ONNX 2.0.4 dans le verrou de dépendances. | Sherpa ONNX 2.0.3. | Conserve 2.0.3 pour la comparaison appariée A/B. L'écart avec le runtime de référence reste une réserve. |
| Événement de mot | Le contrôleur applique directement le statut de `onWordDone`. `onRangeWord` marque le mot courant. | Corroboration par `evaluateLive` pendant la prise. | Export distinct des événements natifs, application du mot terminé, maintien du masque sur désaccord lexical ou omission. Le mot courant ne dévoile rien. Calcul global à la fin. |
| Fin de prise | Réconciliation par `reconcileFinalWordVerdicts`, couvrant correspondances et désaccords natifs. | Filtrage des erreurs par le pont et réconciliation bornée. | La fonction officielle est appelée directement et ses résultats sont traçables à part. Les règles de présentation Hifz conservent leurs garde-fous de dévoilement et de qualification. |
| Micro | `RecitationSession`, record 7.2.0 et record_android 2.3.0, DEFAULT, PCM16 mono 16 kHz, AGC/AEC/NS disponibles, blocs de 2× le minimum Android et tampon de 4×. | AudioRecord.MIC mono 16 kHz, trames de 80 ms. | Configuration audio officielle reproduite dans le propriétaire AudioRecord existant avec les effets par session. Lecture bloquante et pont natif, conservation PCM, arrêt arrière-plan et ACK viennent d'A. Les périphériques Bluetooth, interruptions et délais de bascule matérielle ne sont pas assimilés à record_android. |
| Sévérité | Seuils 0,70/0,75/0,85 pour la relecture d'un mot cible, autre règle dans le correcteur bloquant. | Aucun niveau effectif confirmé sur le suivi. | Aucun sélecteur sans effet démontrable pour le parcours demandé. Les catégories phonétiques restent inactives. |

La comparaison PCM en émulateur mesure le pont et le décodeur avec les mêmes fixtures. La capture physique officielle et les effets Android dépendent du matériel. Les résultats du module natif, de la projection Haafidh et des références doivent être comparés indépendamment. La source publique décrit le fonctionnement de l'application de référence sans constituer une mesure de son APK sur le téléphone.

La sortie native exporte les catégories et positions pendant la prise. Le bilan utilisateur ne promeut que des signalements de mémorisation étayés. Les détails transmis par le moteur ne deviennent ni une transcription certifiée ni une fragilité. La qualification par catégorie, la parité de capture, la veille physique et les mesures de bout en bout jusqu'au pixel QCF restent à démontrer.
