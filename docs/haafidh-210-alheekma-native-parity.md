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
