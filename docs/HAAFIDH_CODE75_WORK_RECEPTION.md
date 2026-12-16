# Réception Work du code 75

15 décembre 2026 UTC · reprise mandat V3 · branche `work/haafidh-210-code75-tajweedformer`.

- HEAD distant vérifié à l'ouverture : `ca980a3559d3a9217d4b384176b65236c99436c3`.
- Preuves réutilisées : 49650729132 (compilation/JVM), 49650699931 (probe SDK), 49652216748 (compilation du calcul), 49659370752 (probe SDK, 28 frontières de calibration contrôlées). Cette dernière campagne ne fournit pas de nombre vérifié de sites comparés dans les artefacts disponibles.
- Phase 0 : ingestion du mandat et vérification de l'applicabilité. La documentation publique décrit un calcul CTC sur la prise entière et la référence d'un verset. La page vitrine décrit un contrôle serveur par verset. La méthode et la calibration d'une prise de plusieurs versets restent à établir.
- Première divergence actuelle : la capture V4 est drainée puis se termine sans évaluation. Aucune voie calibrée multiverset ni aucune transmission des défauts au bilan Haafidh ne sont établies.
- Lot 1 : la fin de prise V4 passe désormais par un événement dédié de capture terminée sans évaluation. Les deux modes bornent la prise au folio et affichent son état sans remise de crédit Hifz. L'observation intégrale autorise une demande d'arrêt automatique, distincte d'un verdict. Aucun scoring de page ni familial n'est encore raccordé.
- Lot 1 distant : `c6e622b782bb3859476ba2f70a5890a984b11a0c`. La campagne 49663583154 a compilé le code ordinaire puis détecté deux assertions source exigeant les anciens gardes explicites (1141 tests, 2 échecs, 3 ignorés). Correction : conserver ces gardes et ajouter les contrôles V4 indépendamment. La campagne SDK 49663583142 a réussi le test d'échantillon et de transport.
- Lot 2 : la parité CTC vérifie valeurs, alternatives, sélection et quatre presets sur 299 sites (29 cas : 21 réemplois de heads, 8 calibrations modifiées, 4 cas opt-in vérifiés avec la politique Haafidh validée uniquement). Exécution JVM locale : 19 tests réussis, avec SHA-256 fournisseur vérifié. Chaque contexte c24_l72, c24_l256 et c8_l64 garde 20 cas à exécuter avec des heads CPU vivants. Les mesures annexes restent hors couverture.
- APK privé : configuration locale distincte versionCode 75 ajoutée avec isolation des variantes et vérification exacte du corpus et de Husary. Les 10 actifs privés extraits du code 64 signé sont tous conformes à l'allowlist SHA-256. Le pack disponible en bibliothèque contient 152 versets. Le corpus canonique amont complet compte 6 236 fichiers et son archive fait 2 754 114 993 octets. L'espace libre de cette session (3,2 Go) ne permet pas de garder l'audio déployé et ses copies de construction. Le secret Actions existant reste utilisable pour les probes. Une disponibilité locale autorisée de la clé, la signature test reconnue, l’espace du build complet et la validation apprenant restent à prouver. Aucun APK privé construit.
- Dépendances locales : pas de SDK Android, Gradle ou `local.properties` dans le checkout. Corpus privé non stagé. Le dépôt public permet les probes de compilation et SDK sans publication de binaire.
- Reprise : récupérer le HEAD distant, vérifier le diff puis examiner `TajweedCaptureBridge.end()`, `VoiceInference.Callbacks` et leurs consommateurs. Vérifier la portée des vecteurs et les mécanismes de staging existants.

- HEAD de reprise V3 : `0a89b1975aa47b2798d8de287ab2affb939f5833`. Campagne 49664587126 vérifiée : compilation application et transport V4, 1 141 tests JVM, 3 ignorés, 0 échec. Campagne 49664587237 : test SDK instrumenté x86_64 réussi. Aucun essai apprenant sur ces campagnes.
- L'inspection du HEAD confirme que la parité étendue (299 sites, 29 cas vérifiés précédemment en local) n'a pas été incluse dans le commit du lot 2. Le test distant ignore encore les cas avec `heads_from`. Reconstitution ciblée de cet acquis et ajout d'un contrôle des sorties réellement produites sur les clips officiels.
- V3 : appliquer C10 et D12–D15 sur un APK unique. Aucune remise à l'utilisateur tant que l'évaluation utile en situation réelle, la correction dans les deux modes, le corpus/audio intégral, l'activation privée et la conformité visuelle et fonctionnelle ne sont pas prouvés.
- Disponibilité contrôlée à la reprise : ni clé locale configurée ni SDK Android/Gradle local, 3,4 Go libres sur le volume de travail, /tmp en mémoire. La clé Actions a fonctionné sur le probe. Réutiliser la vérification des 10 actifs privés, les bytes déjà contrôlés ne sont pas présents dans ce nouveau scratch.
- Décision actuelle : NO-GO pour remise du candidat quasi final. Aucun APK privé construit. Reprise immédiate : parité `heads_from` et CPU isolée, frontière d’applicabilité sur un folio continu, puis parcours des signaux réellement localisés sans seuil nouveau.

- Lot de qualification V3 : sauvegarde de la parité étendue (20 tests locaux, 299 sites/29 prises, sans heads CPU vivants non-default). Réduction des rescans des préfixes à chaque observation, mêmes correspondances exactes ; test ciblé sur un passage répété. Le probe instrumenté doit comparer deux versets fournisseurs (propre et faute implantée) sur CPU aux vecteurs, puis mesurer une prise unique avec Al-Fatiha intégrale et les coordonnées QCF de la page 1. Le probe de folio relève la projection et le dernier mot ; il ne valide aucun seuil prévu pour un verset isolé. Aucun cas de reprise intentionnelle ni transition entre sourates dans ce clip public.

- Source QCF de l'application vérifiée : 604 folios, 6 236 versets, 54 pages multi-sourates, 0 verset coupé. Les index des mots correspondent aux versets des lignes sur 604 pages. Folio 1 : 29 mots. Folio 48 : 128 mots du seul 2:282. Folios 106, 221 et 604 : 125, 128 et 58 mots respectivement. Aucune conclusion acoustique tirée de ce contrôle de données.
- Campagne SDK 49673687139 sur `4245d5b8` : la préparation a vérifié la source audio puis s'est arrêtée avant compilation du probe, FFmpeg absent du runner. Correction : installer le décodeur explicitement dans le job de qualification, puis relancer sur le nouveau SHA. La préparation locale a construit les 56,8 secondes de PCM et les 7 références du folio 1.
- Correctif indépendant : pendant une prise et lorsqu'aucune analyse n'est applicable, le bouton bilan des deux modes conserve son action et n'affiche aucun compteur à zéro. Révision active V4 ignore les anciens rapports dans le chemin encore non évalué. Le compteur qualifié et la correction restant à intégrer, ce lot ne rend pas le parcours apprenant recevable.

- Campagne application 49673687097 sur `4245d5b8` : échec à la compilation du nouveau test sur le stub Android. Remplacement de `JSONObject.keySet()` par `keys()`, API commune. Aucun test de cette campagne n'a été exécuté. JVM autonome après correction : 20 tests réussis, 299 sites/29 prises.
- Calibration fournisseur : `insertion=off` dans les 4 contextes distribués. Aucune alternative du calcul sites 1–9 ne corrige l'omission, l'ajout ou la substitution d'un mot entier comme catégorie lexicale. `cons_sub`/`cons_del` et les classes voyelles sont calibrées pour des unités et une référence applicables. Aucune projection de ces verdicts sur un mot omis ou une phrase remplacée. Le cas wa et le cas biḥamdi rabbika n'ont pas de preuve au niveau de l'application.
- Le seuil de remise D12 bloque en amont du conditionnement. Étape suivante après le probe : déterminer une voie officielle de contrôle lexical et multi-verset applicable ou obtenir cette capacité du fournisseur, puis raccorder les seules évaluations prouvées au bilan commun. Aucune correction apprenant démontrée ni release V4 activée.

- Campagne SDK 49674103607 avec décodeur installé : la préparation PCM a passé. Arrêt à la même compilation de `JSONObject.keySet()` avant instrumentation. Le remplacement par `keys()` est au commit `8d68780d`. Nouveau déclenchement SDK avec contrôle explicite du rapport XML de parité : nombre exact de sites et de cas, aucun test de parité ignoré silencieusement.

- Campagne SDK 49674685537 : après préparation audio, Maven Central a renvoyé HTTP 429 sur les dépendances AGP. Aucun test de cette campagne exécuté. Job suivant : reprise avec temporisation unique uniquement pour HTTP 429, décodeur et assertions corrigés.
- Lot confidentialité et état : alerte connectivité basée sur les champs `lease` et `refreshAfter` du diagnostic local SDK, sans date de renouvellement estimée. Erreurs de connexion et refus d'activation localisés aux deux points d'entrée. Nécessite vérification d'appareil et de bail ; aucune mesure de renouvellement déclarée.
- Intégrité visuelle côté source : les 23 fichiers contractuels et leurs affectations ont passé le contrôle, ainsi que 21 silhouettes de référence. Deux dessins historiques nécessitent les références visuelles et l'APK installé. Aucune capture apprenant de cette branche.

- Dernier lot app compilé avec V4 : `eaaf6147ea55c825d14cdfce2f288cecb1538ea1`, campagne 49675179333 réussie. La campagne SDK 49675179617 sur le même commit confirme 299 sites/29 cas et 28 frontières sur l'émulateur ; l'instrumentation du nouveau contrôle s'arrête ensuite avant les mesures. Isoler l'observation du folio continu du contrôle des vecteurs vivants, identifier leur premier écart dans le rapport expurgé et conserver la campagne rouge si l'un échoue.
- Patrick Hand côté source : Ŋ/ŋ, Ë/ë et Ñ/ñ sont présents. Les caractères de translittération ḥ, ṭ, ṣ, Ṣ et ẓ utilisés dans les ressources WO nécessitent la validation visuelle du rendu de secours sur le candidat.

- Campagne SDK 49676199681 sur `93eac193` : parité 299 sites/29 prises, frontières 28. Contrôle public page 1 : la prise PCM finit avec des heads, mais le projecteur n'ancre aucun des 29 mots. Le contrôle par verset échoue au rapprochement modèle/index avant toute estimation de sites vivants. Le prochain lot mesure séparément les unités reconnues, les ancrages, l'identité exacte et compare le transport PCM au transport officiel `listen(from=FloatArray)` sur le même audio public. Les assertions bloquent toujours la qualification en cas de divergence.
- Portée publiée : l'évaluation est ajustée au verset récité du début à l'arrêt ; la documentation limite le cas multi-versets aux frontières où l'apprenant s'arrête et exclut le dernier mot en liaison. Aucune segmentation arbitraire n'a été appliquée. L'index public plus récent du modèle 4.1.5 a aussi `insertion=off` dans ses cinq contextes ; aucun changement de modèle ni de calibration du produit.

### Décision V3 au dernier état vérifié

- SHA du lot de diagnostic : `b9a7998a19c7188fcb684083ab8d828cca8e31fc`. Campagne SDK 49677333229, job 153017096798, terminée en échec instrumenté. La campagne confirme 299 sites/29 cas figés, 28 frontières sur l'émulateur et 21 sites sur deux clips officiels CPU évalués selon les quatre presets. Le contrôle CPU échoue ensuite sur l'identité : build chargé `5deaf748fe5f02f150d7c7b074356097583c7e5b`, absent de l'index pour la calibration vérifiée. Le hash de calibration correspond. Les trois autres contextes ont chacun 20 cas vivants à vérifier.
- Folio 1 QCF : Al-Fatiha continue, 56,816 s, 29 coordonnées canoniques sur sept versets. La prise PCM a duré 22,533 s sur x86_64 et a livré 203 tokens, représentés comme un seul groupe de mot par le découpage aux barres du raccordement. **0/29 mots ancrés, dernier mot absent**. Le contrôle par `model.listen(from=FloatArray)` sur les mêmes échantillons livre aussi 203 tokens et 0/29 ancrage. La panne constatée est au passage unités → mots → coordonnées, indépendamment des deux modes de transport testés. Aucun audio utilisateur et aucune mesure annoncée pour BOOX.
- Le build produit dans la dernière campagne applicative qualifiée `eaaf6147ea55c825d14cdfce2f288cecb1538ea1` (49675179333) compile avec et sans le SDK V4. JVM : 1 142 recensés, 3 ignorés, 0 échec ni erreur. Les deux commits suivants modifient seulement le probe, son script et ce suivi.
- **NO-GO D12** : un folio ordinaire n'a pas franchi l'ancrage et les trois familles lexicales n'ont pas de verdict officiel applicable démontré. Les classes de consonnes et de voyelles vues dans la parité ne suffisent pas à établir le bilan, le verrou et la correction dans les deux modes. D13 à D15 et les captures sur APK candidat restent à exécuter. Aucun APK privé quasi final assemblé ni remis.
- Reprise exacte du défaut d'ancrage : `TajweedReferenceAnchors.observedAnchors` reçoit le résultat de `TajweedPcmSession.completedWords` avec un seul groupe pour ce folio. Chercher une source officielle de frontières de mots exploitable dans ce contexte, vérifier qu'elle correspond au modèle et à sa calibration, puis rejouer les deux transports sur le même audio public. Le correctif ne peut pas traiter la concaténation hypothétique en mots attendus comme une observation. Pour D12, obtenir une méthode officielle applicable aux trois familles lexicales et aux frontières des prises enchaînées, puis qualifier réellement le parcours de correction. Les commandes de staging privé ci-dessous s'appliquent ensuite.
- Campagnes actives : aucune sur les derniers lots. Une simple actualisation de ce point de reprise ne déclenche pas la CI.

### Signaux du SDK épinglé à 4.1.2

| Sortie | Consommation établie | Portée |
|---|---|---|
| `log_probs` | Décodage SDK, observation et vraisemblance CTC | Le décodage ne fournit aucun verdict. |
| `inter1_log_probs` | Deuxième tête CTC, fusion officielle | Vecteurs du contrôle par site. |
| `timing_log_probs` | Demandée, contrôlée au transport | Sources de durée et d'alignement, pas de diagnostic livré. |
| `attr_qalqalah`, `gem` | Demandées, contrôlées au transport | `experimental` et `off` dans le contexte c16_l64 vérifié. |
| `inter4_log_probs`, `id_log_probs` | Non demandées par Haafidh | Pas de pondération ni de seuil ajouté. |
| `attr_tafkheem`, `attr_ghunna`, `attr_face` | Non demandées par Haafidh | Aucun diagnostic activé. |
| `boundary`, `conf` | Non exploitées directement par Haafidh | Aucune confiance d'affichage utilisée comme seuil. |

Le bloc officiel `word` évalue les variantes phonétiques d'un mot connu et exclut une variante qui le vide. Il ne valide ni une omission lexicale, ni une insertion, ni la transcription d'un autre mot. Source technique : https://sdk.quranlab.ai/docs/engine (étape 14). Les compteurs et rapports techniques du SDK sont distincts du partage audio ; l'application n'envoie pas de rapport de jugement facultatif.

### Reprise du conditionnement privé

Réutiliser les actifs contrôlés du code 64, copier exclusivement les 10 fichiers attendus dans `hifz-app/src/private114/assets`, préparer le corpus Husary autorisé avec `scripts/prepare_husary_muallim_audio.py --delivery embedded-in-personal-apk` sous `audio/husary-muallim` dans la racine audio privée. Vérifier les deux racines avec `python3 scripts/verify_code75_private_test.py <assets-corpus> <racine-audio>`. En environnement privé déjà provisionné (SDK, clé développement et identité de signature de test autorisée), le mode `HAAFIDH_V4_PRIVATE_TEST=1` et `HAAFIDH_V4_PRIVATE_AUDIO_ROOT` activent `:hifz-app:assembleDebug` (sans `HAAFIDH_V4_SDK_PROBE`). Vérifier package/version avec aapt puis le certificat avec apksigner. Garder la release V4 désactivée. Ne déclencher l'assemblage candidat qu'après traitement du verrou D12.

### Grille du candidat V3

| ID | Mode | Environnement | État | Contrôle | Preuve / limite |
|---|---|---|---|---|---|
| A01 | Lecture masquée | Candidat privé | NON TESTÉ | Activation et renouvellement autorisés, partage audio désactivé; aucun fallback | Réception à exécuter |
| A01 | Révision active | Candidat privé | NON TESTÉ | Activation et renouvellement autorisés, partage audio désactivé; aucun fallback | Réception à exécuter |
| A02 | Commun / spécifique selon contrôle | Candidat privé | NON TESTÉ | Référence/calibration signées, contexte réel par prise, 38 unités et géométrie vérifiée | Réception à exécuter |
| A03 | Commun / spécifique selon contrôle | Candidat privé | NON TESTÉ | Vecteurs officiels : valeurs, alternatives, égalités, seuils, variantes, couverture mesurée | 299 sites et 29 cas sur 49677333229 ; 21 sites CPU concordants à titre de contrôle sur un build non indexé |
| A04 | Lecture masquée | Candidat privé | NON TESTÉ | Un seul micro; aucune écriture PCM ni partage audio; drainage intégral | Réception à exécuter |
| A04 | Révision active | Candidat privé | NON TESTÉ | Un seul micro; aucune écriture PCM ni partage audio; drainage intégral | Réception à exécuter |
| A05 | Lecture masquée | Candidat privé | NON TESTÉ | Veille/retour, permission, annulation et panne; générations obsolètes rejetées | Réception à exécuter |
| A05 | Révision active | Candidat privé | NON TESTÉ | Veille/retour, permission, annulation et panne; générations obsolètes rejetées | Réception à exécuter |
| A06 | Lecture masquée | Candidat privé | NON TESTÉ | Lecture propre et pauses, aucun mot anticipé; dernier mot et latence | Réception à exécuter |
| A06 | Révision active | Candidat privé | NON TESTÉ | Lecture propre et pauses, aucun mot anticipé; dernier mot et latence | Réception à exécuter |
| A07 | Lecture masquée | Candidat privé | NON TESTÉ | Reprise 2–3 mots, mot répété, passage similaire; aucun saut de page ni pénalité | Réception à exécuter |
| A07 | Révision active | Candidat privé | NON TESTÉ | Reprise 2–3 mots, mot répété, passage similaire; aucun saut de page ni pénalité | Réception à exécuter |
| A08 | Lecture masquée | Candidat privé | NON TESTÉ | 604 folios QCF, page 48, 106/221/604, Basmala, waqf/wasl; capture continue | Réception à exécuter |
| A08 | Révision active | Candidat privé | NON TESTÉ | 604 folios QCF, page 48, 106/221/604, Basmala, waqf/wasl; capture continue | Réception à exécuter |
| B01 | Lecture masquée | Candidat privé | BLOQUÉ | Analyse page entière documentée; reprise/arrêt partiel traités sans faux verdict | La prise continue de folio est testée au transport ; 0/29 ancrage. Aucun score de folio app. |
| B01 | Révision active | Candidat privé | BLOQUÉ | Analyse page entière documentée; reprise/arrêt partiel traités sans faux verdict | La prise continue de folio est testée au transport ; 0/29 ancrage. Aucun score de folio app. |
| B02 | Lecture masquée | Candidat privé | NON TESTÉ | Mot omis réellement détecté et localisé; mot non reconnu ≠ omission | Réception à exécuter |
| B02 | Révision active | Candidat privé | NON TESTÉ | Mot omis réellement détecté et localisé; mot non reconnu ≠ omission | Réception à exécuter |
| B03 | Lecture masquée | Candidat privé | NON TESTÉ | Ajout confirmé et ancrage inter-mots réel; insertion off non inventée | Réception à exécuter |
| B03 | Révision active | Candidat privé | NON TESTÉ | Ajout confirmé et ancrage inter-mots réel; insertion off non inventée | Réception à exécuter |
| B04 | Lecture masquée | Candidat privé | NON TESTÉ | Substitution de mots ou passage, cas biḥamdi rabbika vs biḥamdika | Réception à exécuter |
| B04 | Révision active | Candidat privé | NON TESTÉ | Substitution de mots ou passage, cas biḥamdi rabbika vs biḥamdika | Réception à exécuter |
| B05 | Lecture masquée | Candidat privé | NON TESTÉ | Substitution/suppression phonétique; exemple ya/ta, attendu/alternative étayés | Réception à exécuter |
| B05 | Révision active | Candidat privé | NON TESTÉ | Substitution/suppression phonétique; exemple ya/ta, attendu/alternative étayés | Réception à exécuter |
| B06 | Lecture masquée | Candidat privé | NON TESTÉ | Fatḥa/kasra/ḍamma, insertion/suppression/substitution calibrées | Réception à exécuter |
| B06 | Révision active | Candidat privé | NON TESTÉ | Fatḥa/kasra/ḍamma, insertion/suppression/substitution calibrées | Réception à exécuter |
| B07 | Lecture masquée | Candidat privé | NON TESTÉ | Madd, shadda, ghunnah, qalqalah uniquement si applicable et validé; limitation sinon | Réception à exécuter |
| B07 | Révision active | Candidat privé | NON TESTÉ | Madd, shadda, ghunnah, qalqalah uniquement si applicable et validé; limitation sinon | Réception à exécuter |
| B08 | Lecture masquée | Candidat privé | NON TESTÉ | Mêmes récitations 4 presets; familles indépendantes; même dévoilement | Réception à exécuter |
| B08 | Révision active | Candidat privé | NON TESTÉ | Mêmes récitations 4 presets; familles indépendantes; même dévoilement | Réception à exécuter |
| B09 | Lecture masquée | Candidat privé | NON TESTÉ | Reprise corrigeant ou non le défaut; identité exacte, pas de doublon | Réception à exécuter |
| B09 | Révision active | Candidat privé | NON TESTÉ | Reprise corrigeant ou non le défaut; identité exacte, pas de doublon | Réception à exécuter |
| B10 | Lecture masquée | Candidat privé | NON TESTÉ | Une prise/page/génération; pas de défaut historique ni de fragilités | Réception à exécuter |
| B10 | Révision active | Candidat privé | NON TESTÉ | Une prise/page/génération; pas de défaut historique ni de fragilités | Réception à exécuter |
| C01 | Lecture masquée | Candidat privé | NON TESTÉ | Fin automatique et demande manuelle; zéro évalué distinct de non évalué | Réception à exécuter |
| C01 | Révision active | Candidat privé | NON TESTÉ | Fin automatique et demande manuelle; zéro évalué distinct de non évalué | Réception à exécuter |
| C02 | Lecture masquée | Candidat privé | NON TESTÉ | Silence, arrêt partiel, dernier mot manquant, fin de page, tentative page suivante | Réception à exécuter |
| C02 | Révision active | Candidat privé | NON TESTÉ | Silence, arrêt partiel, dernier mot manquant, fin de page, tentative page suivante | Réception à exécuter |
| C03 | Lecture masquée | Candidat privé | NON TESTÉ | Verrou pendant analyse et défauts; neutres non bloquants; sortie technique | Réception à exécuter |
| C03 | Révision active | Candidat privé | NON TESTÉ | Verrou pendant analyse et défauts; neutres non bloquants; sortie technique | Réception à exécuter |
| C04 | Lecture masquée | Candidat privé | NON TESTÉ | Premier défaut sélectionné, Husary 5 mots avant/après, aucune validation par écoute | Réception à exécuter |
| C04 | Révision active | Candidat privé | NON TESTÉ | Premier défaut sélectionné, Husary 5 mots avant/après, aucune validation par écoute | Réception à exécuter |
| C05 | Lecture masquée | Candidat privé | NON TESTÉ | Relecture applicable, réussite ou échec, coche secours; aucune validation par silence | Réception à exécuter |
| C05 | Révision active | Candidat privé | NON TESTÉ | Relecture applicable, réussite ou échec, coche secours; aucune validation par silence | Réception à exécuter |
| C06 | Lecture masquée | Candidat privé | NON TESTÉ | Défauts multiples même mot, retrait du seul défaut traité, synchro affichage | Réception à exécuter |
| C06 | Révision active | Candidat privé | NON TESTÉ | Défauts multiples même mot, retrait du seul défaut traité, synchro affichage | Réception à exécuter |
| C07 | Lecture masquée | Candidat privé | NON TESTÉ | Trois surlignages, frise à droite, compteur, détail même registre | Réception à exécuter |
| C07 | Révision active | Candidat privé | NON TESTÉ | Trois surlignages, frise à droite, compteur, détail même registre | Réception à exécuter |
| C08 | Lecture masquée | Candidat privé | NON TESTÉ | Cinq symboles approuvés; neutre encadré hors compteur/frise; identité stable | Réception à exécuter |
| C08 | Révision active | Candidat privé | NON TESTÉ | Cinq symboles approuvés; neutre encadré hors compteur/frise; identité stable | Réception à exécuter |
| C09 | Lecture masquée | Candidat privé | NON TESTÉ | Feuilletage manuel RTL; micro repris seulement après bon folio affiché | Réception à exécuter |
| C09 | Révision active | Candidat privé | NON TESTÉ | Feuilletage manuel RTL; micro repris seulement après bon folio affiché | Réception à exécuter |
| C10 | Commun / spécifique selon contrôle | Candidat privé | NON TESTÉ | Signal officiel applicable, seuil et famille, représentation pédagogique indépendante; aucun benchmark ni serveur | Complément V3 intégré à la grille, captures du candidat manquantes |
| D01 | Commun / spécifique selon contrôle | Candidat privé | NON TESTÉ | BOOX, smartphone portrait/paysage, tablette, auto et override; aucune refonte | Réception à exécuter |
| D02 | Commun / spécifique selon contrôle | Candidat privé | NON TESTÉ | FR/EN/WO, Patrick Hand et diacritiques; messages courts et cohérents | Réception à exécuter |
| D03 | Commun / spécifique selon contrôle | Candidat privé | NON TESTÉ | 23 pictos historiques une ligne sans labels; crème/noir, barre état visible | Réception à exécuter |
| D04 | Commun / spécifique selon contrôle | Candidat privé | NON TESTÉ | Sabqi/Itqān/consolidation/renforcement, validation, planning et révisions inchangés | Réception à exécuter |
| D05 | Commun / spécifique selon contrôle | Candidat privé | NON TESTÉ | Joker 5 semaines en milieu de semaine; pas de crédit fantôme ni rappels fragilités | Réception à exécuter |
| D06 | Commun / spécifique selon contrôle | Candidat privé | NON TESTÉ | Sauvegarde/restauration et intégrité des acquis; test parallèle sans migration destructive | Réception à exécuter |
| D07 | Commun / spécifique selon contrôle | Candidat privé | NON TESTÉ | 604 pages, audio Husary intégré, Tafsir, Atlas, Mutashabihat, FR/WO; pas de synthétique | Réception à exécuter |
| D08 | Commun / spécifique selon contrôle | Candidat privé | NON TESTÉ | Manifest/réseau/stockage; aucune clé/audio/asset privé publié | Réception à exécuter |
| D09 | Commun / spécifique selon contrôle | Candidat privé | NON TESTÉ | Latence dévoilement/bilan, mémoire page longue, faux positifs/site/page, taux non évalué | Réception à exécuter |
| D10 | Commun / spécifique selon contrôle | Candidat privé | NON TESTÉ | APK réel code 75 package test; checksum, certificat, installation et démarrage | Réception à exécuter |
| D11 | Commun / spécifique selon contrôle | Candidat privé | NON TESTÉ | Émulateur vs BOOX physique explicitement séparés, captures réelles, GO/NO-GO | Réception à exécuter |
| D12 | Commun aux deux modes | Aucun candidat ; preuve SDK x86_64 | ÉCHEC | Page multiverset et cinq familles démontrées en positif et négatif dans les deux modes aux quatre sensibilités | 0/29 mots ancrés dans les deux transports de contrôle, voies lexicales non démontrées |
| D13 | Commun aux deux modes | Candidat privé | BLOQUÉ | Programme, consultation, audio, correction, reprise, validations, Joker et restauration sur le même candidat | APK privé absent |
| D14 | Commun aux deux modes | Candidat privé | NON TESTÉ | Écarts test et production justifiés, options de prévisualisation, activation, restrictions release et migration identifiées | Configuration code 75 isolée au niveau source, identité et contenu de l’APK à contrôler |
| D15 | Commun aux deux modes | Candidat privé | BLOQUÉ | Même APK identifié et vérifié, aucun P0/P1 ouvert, P2 documentés, réserves physiques isolées | NO-GO, preuves de réception sur candidat absent |
| P01 | Commun / spécifique selon contrôle | Candidat privé | NON TESTÉ | Checkpoint distant régulier, SHA stable/WIP, preuves et commandes de reprise | Réception à exécuter |

## 16 décembre 2026 — révision Code 75-8 Carryover

Reprise vérifiée sur `work/haafidh-code75-8-quran-tarteel-carryover` à `d15592c0fd5153e58873ebdf53a4a55cf169b670`. Le mandat `integration/code75-carryover/GO_WORK_CODE75_8.txt` prévaut pour le vocal. ZIP V3 consolidé et complément visuel lus. Les réserves de la grille précédente documentent une autre intégration V4 et ne sont pas des résultats acoustiques du Carryover.

### État sauvegardé et preuve technique

- Campagne préparatoire [49776513399](https://github.com/applicreation0-web/quran-hafidh/actions/runs/49776513399) à `957b0f6d`. Drain du dernier transcript et fin vide, quatre tests de transport.
- Campagne [49778327828](https://github.com/applicreation0-web/quran-hafidh/actions/runs/49778327828) à `111466a6`. Analyse Dart sans erreur, six tests réussis, SDK Flutter officiel résolu en `4.2.2`, Android natif attendu `ai.quranlab:tajweedformer:4.1.2` d'après le lock du plugin. Les 604 pages, les 54 pages multi-sourates, 6 236 versets et 77 432 mots QCF v2 ont été contrôlés contre les 77 433 groupes de la référence Quran Tarteel `f69cbb47544cb5b7527a42dbbfcaf97a1a8022d2`. Seul écart de nombre par verset dans cette référence, 15:7. Ses deux premiers groupes restent distincts et pointent vers le premier mot QCF. Les ouvertures ont le même nombre de mots ici. Le tableau d'expansion R011 de l'ancien chemin natif n'est pas appliqué au corpus de Quran Tarteel.
- `458528745a46a59cd6357855fcd47cee8872f725` raccorde le flux PCM16 à l'API push du SDK et au calculateur Quran Tarteel dans la variante Android interne. Le même flux porte la génération, les observations puis le lot natif final. La dernière observation est livrée avant la fin de prise. Le partage SDK est désactivé et contrôlé à l'ouverture et avant la prise. La fermeture annule une prise encore ouverte. Le code Haafidh ne configure aucun seuil acoustique. La licence amont est incluse au staging AAR. Ce lot n'active pas le nouveau pont dans la variante privée ou la release.
- [49779324092](https://github.com/applicreation0-web/quran-hafidh/actions/runs/49779324092) à `45852874`. Analyse Dart et six tests réussis. L'étape Android échoue avant l'assemblage de Haafidh sur `:quranlab_tajweedformer:javaDocReleaseGeneration`, avec `PermittedSubclasses requires ASM9` dans Dokka. Le staging limite le contournement à la tâche de génération de documentation du plugin dans le module Flutter temporaire. Aucun changement de source ou de version du SDK.
- Campagne à `bdd8fffa`. AAR du module et du plugin construits, tests JVM et APK de qualification Android assemblés et installés sur Pixel 6 émulé x86_64 Android 35. L’instrumentation de la Fatiha s’arrête avec `shortMsg=Process crashed` avant tout résultat de couverture ou de délai. Le manifeste AAR contient les SHA-256 `1ac6308cb2ce842f6f148c77e80d83dfdd6482032d3606b8210dc4d4409d5433` (module) et `8840b9afdbe70f64f09e42ec63cc40cfed660cf2d432c16bd48f883abd674d67` (plugin). Aucun binaire temporaire téléversé. [49780342359](https://github.com/applicreation0-web/quran-hafidh/actions/runs/49780342359)
- Le second essai reproduit le crash après installation. La trace Android identifie une `java.lang.SecurityException` dans le thread `WM.task-2`. Le manifeste debug classique retire `INTERNET` et `ACCESS_NETWORK_STATE`. Android impose `ACCESS_NETWORK_STATE` aux tâches JobScheduler sous contrainte réseau depuis Android 14. La variante Carryover interne utilise désormais son propre manifeste et le test vérifie les permissions dans l'APK assemblé. La trace ne contient pas le message complet de l'exception. La campagne après correctif doit vérifier la causalité. [49782107842](https://github.com/applicreation0-web/quran-hafidh/actions/runs/49782107842) · [API JobScheduler](https://developer.android.com/reference/android/app/job/JobInfo.Builder)
- Après correction des permissions, la variante Android compile, s'installe et termine la prise continue de la Fatiha sur Pixel 6 émulé x86_64, Android 35. Préréglage natif `normal`. Le lot drainé totalise **29 événements natifs**. Le dernier mot (`1:7:9`) est dévoilé avant l'accusé. La projection dévoile **27/29 mots QCF** et échoue au contrôle de couverture. Le délai arrêt explicite → accusé du calculateur est **856 ms sur un essai**, via lecture PCM publique. Le journal de cette campagne ne publie pas les coordonnées ou les verdicts des deux mots absents. Aucune faute apprenant n'est confirmée sur cette base. [49784102421](https://github.com/applicreation0-web/quran-hafidh/actions/runs/49784102421) · [Code testé](https://github.com/applicreation0-web/quran-hafidh/commit/18f6ae9c13c1b8d1e3134b7168fc8ba333208eab)
- Code 74 [49770808269](https://github.com/applicreation0-web/quran-hafidh/actions/runs/49770808269), preuve limitée de projection. Pages 14 et 15 en PCM public, respectivement 121/121 et 123/123 mots projetés, avec parité entre les sorties du moteur 74 et son affichage. Les montages d'omissions n'établissent ni la justesse acoustique du 74 ni une comparaison 74/75 sur des erreurs humaines.

### Réception du 75-8

| Exigence du mandat | État | Périmètre et première dépendance |
|---|---|---|
| A. Source exacte, transport et géométrie | PASS pour le lot Dart `111466a6` | Tests Flutter, pas d'inférence Android dans cette campagne. Source amont inchangée hors commandes et événements de transport. |
| A. Configuration et assemblage Android final | PASS assemblage interne, NON TESTÉ sur le candidat privé | Le pont est sélectionnable dans la variante SDK interne et transmet les diagnostics. Il conclut en état non évalué. L'identité APK, le modèle réellement utilisé et les ABI du candidat restent à attester. |
| B. Frise, surlignage, compteur, bilan et correction | BLOQUÉ | Le registre de correction commun n'accepte pas encore les diagnostics Quran Tarteel. Le contrôleur Android hérité consomme les observations, pas le lot natif final. Il faut câbler le registre sélectionné et les deux commandes, sans convertir une absence de signal en faute ou en réussite. Le placement structurel des mots ne prouve pas l'alignement acoustique. |
| C. Cas acoustiques et géométrie réelle | ÉCHEC de couverture sur la Fatiha correcte | 27/29 mots dévoilés, 29 événements natifs, dernier mot présent. Exercices Baqarah, Nissa, pages 14/15/604, bascule de sourate, recherche bornée et reprises arrière NON TESTÉS sur ce pont. |
| D. Parcours des deux modes, Husary et non-régression | NON TESTÉ | Bilan auto, verrou, relecture ciblée, secours, reprise, feuilletage RTL, rappels confirmés demandés par l'actualisation, FR/EN/WO et opérations Hifz doivent être exercés sur le candidat. |
| E. Mesures | Mesure isolée sur émulateur | Arrêt explicite du flux PCM public → accusé final, 856 ms, n=1, Fatiha, preset normal. Dévoilement, relecture, p50, p95 et maximum du protocole NON TESTÉS. |
| F. Captures et BOOX | NON TESTÉ | Aucune capture du candidat. BOOX physique non reçu. |
| D14–D15. Candidat privé et remise | NO-GO | Aucun binaire privé qualifié ou signé, aucune release. Corpus privé, pack complet 6 236 pistes Husary et clé d'activation absents du workspace. Le packaging privé reste réservé au workspace personnel selon le mandat. |

| Famille critique | Signal de l'amont | easy | normal | hard |
|---|---|---|---|---|
| Omission de mot | `skipped` marque un saut de l'alignement lorsqu'un mot ultérieur est apparié. Le verdict ne distingue pas un mot réellement omis d'un mot prononcé puis mal reconnu. Une absence du dernier mot ne fournit pas de verdict d'omission sans ancre suivante. Ces cas restent neutres. | NON TESTÉ | NON TESTÉ | NON TESTÉ |
| Substitution de consonne | `normal / replace` signale un remplacement consonantique selon le calculateur. Les chaînes de phonèmes décrivent une portée native. La localisation d'une lettre et la justesse sur ya/ta restent à établir. | NON TESTÉ | NON TESTÉ | NON TESTÉ |
| Substitution de voyelle courte | `tashkeel / replace` signale un écart de voyelle dans la portée native. L'identification et la localisation acoustiques de la substitution demandée restent à établir. | NON TESTÉ | NON TESTÉ | NON TESTÉ |

Effectifs acoustiques 75-8 par cellule indisponibles. TP, FN, FP, mots corrects et non reconnus restent sans dénominateur. Les preuves synthétiques du worker contrôlent l'ordre des messages, sans fournir de scores acoustiques.

### Point de reprise

1. Utiliser la campagne 49784102421 comme preuve Android et comme cas de couverture à corriger. Avant d'étendre les tests, tracer sur la Fatiha les deux coordonnées absentes et leurs verdicts natifs, puis isoler l'écart source ou projection en conservant le preset et la prise. Le script `bash integration/code75-carryover/stage_android.sh <répertoire neuf>` fabrique l'AAR à partir de la source épinglée et écrit son manifeste SHA-256 et le lock résolu. Passer le dépôt Maven généré via `HAAFIDH_CARRYOVER_REPO` avec `HAAFIDH_V4_SDK_PROBE=1` pour la variante interne.
2. Relier `v4_carryover_final` à un registre par prise et folio, avec les mêmes composants de rendu et de correction du code 74 dans les deux modes. Mettre à jour la portée avec l'API amont documentée et auditer les transitions et reprises de deux à trois mots. Garder hors faute confirmée toute omission sans preuve acoustique suffisante. Poursuivre les contrôles positifs des deux substitutions indépendamment de ce blocage.
3. Enregistrer les sorties natives brutes, les coordonnées, le profil retenu et les états finaux pour des récitations correctement annotées. Exercer tous les contrôles de la grille 03 et du complément visuel avec le même candidat avant de décider de la remise. Les deux archives Husary identifiées dans la bibliothèque portent sur les pages 01–22 et ne constituent pas un pack intégral ni un jeu d'erreurs humaines annotées.

## 16 décembre 2026 — reprise sous le mandat TXT final

Point de départ GitHub vérifié à `67a6f0aa`. Le mandat `integration/code75-carryover/GO_WORK_CODE75_8_FINAL.txt` maintient la qualification malgré une couverture native partielle. L'audit `f54449ad` guide le raccordement. Les références et le calcul acoustique épinglés ont été conservés.

- La campagne `49792162249` passe les six tests d'intégration Dart. La suite Quran Tarteel avec le seul ajout de transport compte 29 succès et un échec du test sur un phonème de faible confiance dans un mot de quatre consonnes. Le même test échoue dans les sources amont **sans le patch de transport**, à nouveau 29 succès et un échec, dans la campagne `49792838545`. Le calculateur et le seuil du test restent intacts. La qualification fournisseur et la vérification Android sont exécutées en jobs distincts pour conserver les deux résultats.
- Android utilise le lot final pour créer les signalements localisés et les vérifications neutres. Les mêmes objets de journal passent au registre de fin de page partagé par Lecture masquée et Révision active. Le SDK sélectionne `easy`, `normal` ou `hard`. Le profil d'affichage choisit Essentiel ou Intégral indépendamment. Les événements `skipped` restent vérifiables comme mots non reconnus. Tarteel n'émet pas de verdict indépendant d'omission confirmée. Un contrôle de relecture exige la reconnaissance du mot visé et applique le profil de familles actif.
- Le test PCM consigne désormais les coordonnées, le verdict natif et la projection des mots non dévoilés. La vérification du registre utilise le même lot réel dans les deux modes et vérifie aussi la sérialisation des objets. Ce test n'exerce ni la capture micro réelle ni les interfaces des deux modes. Les essais multipage, la reprise arrière et le franchissement continu d'une frontière de sourate restent à qualifier.
- La variante privée requiert maintenant le module Carryover. Le build personnel doit recevoir les entrées de compilation d'origine. La clé du SDK est disponible au job interne GitHub, tandis que le workspace privé n'a ni clé autorisée ni SDK Android local. Les sources visibles de Husary fournissent des pistes par verset. La fenêtre exacte de cinq mots de chaque côté requiert des bornes vérifiées pour ces mêmes pistes. La lecture de versets entiers reste un écart.

### Actualisation de l'exécution et des critères

- QUL référence des segments par mot pour un enregistrement Muʿallim par verset. La fiche de la ressource indique une licence non confirmée et un téléchargement avec compte. L'identité des fichiers audio spécifiques à ces repères n'est pas établie face au pack EveryAyah existant. Haafidh conserve l'écoute locale par verset. La fenêtre ±5 mots devient non bloquante conformément à l'actualisation. [Ressource QUL](https://qul.tarteel.ai/resources/recitation/mahmoud-khalil-al-husary-muallim)
- Une relecture validée exige la reconnaissance du mot visé et l'absence de diagnostic dans le profil activé. Les diagnostics secondaires désactivés ne bloquent plus la validation. Le code retient l'état d'alignement `skipped` comme motif de vérification distinct d'un mot sans reconnaissance et hors compteur des défauts.
- Les décisions de correction réemploient le registre de renforcement à deux rappels et sa validation sur deux séances actives ultérieures. Un écart neutre reste hors de ce registre. En Lecture masquée la référence de départ est la dernière séance active déjà validée.
- Les dix ressources privées attendues ont été extraites localement de l'APK code 64 signé sauvegardé par l'utilisateur. Chaque ressource correspond à l'empreinte attendue par le compilateur privé. Les ressources et l'APK source restent hors du dépôt. Le flux de préparation audio réutilise le script d'origine et le fournisseur EveryAyah.
- La réception physique BOOX est un contrôle distinct. Un appareil physique indisponible sera indiqué NON TESTÉ. Le GO du candidat dépend des contrôles techniques, acoustiques et apprenant effectivement exécutés.

### Contrôles de réception de la reprise

Ce relevé remplace le dernier état des ressources, de la relecture et du raccordement du registre dans les sections précédentes.

| Contrôle | Résultat et périmètre |
|---|---|
| Intégration Dart | PASS. Six tests et analyse Dart dans la [campagne groupée](https://github.com/applicreation0-web/quran-hafidh/actions/runs/49795855630). |
| Tests natifs fournisseur | FAIL préexistant. 29 réussites, un échec dans les sources épinglées non modifiées sur le cas de faible confiance sur un mot de quatre consonnes. Même échec avec la couche de transport. Les seuils restent ceux du calculateur amont. |
| Assemblage Android et tests JVM | PASS pour la variante interne et son instrumentation. Les tests de registre vérifient le filtrage de la relecture et deux séances actives ultérieures distinctes. |
| Couverture Fatiha, raccordement Android | Dans le [premier essai du registre commun](https://github.com/applicreation0-web/quran-hafidh/actions/runs/49793471994), 29 événements natifs, 27 mots dévoilés sur 29, dernier mot dévoilé. `1:3:1` et `1:3:2` sont tous deux `skipped` côté moteur et donnent deux vérifications neutres. Les deux modes consomment les mêmes données dans le test. Le délai arrêt explicite → accusé de traitement est de 588 ms pour cette prise. |
| Projection jusque dans frise, Mushaf, compteur et bilan du candidat | NON TESTÉ sur l'interface du candidat. Le test instrumenté couvre l'entrée réelle du registre et le journal dans les deux modes. |
| Parcours apprenant de bout en bout | NON TESTÉ sur le candidat. Le verdict final du moteur, le filtre de relecture et les rappels sont raccordés. L'ouverture automatique du bilan, le verrouillage, l'écoute, le microphone, la coche de secours, les deux séances et le feuilletage RTL restent à exercer sur un même APK dans les deux modes. Il faut aussi exercer la veille, les reprises de deux ou trois mots et les interruptions. |
| Captures et préservation de l'interface | NON TESTÉ sur le candidat. Aucune capture réelle du candidat à joindre. Les profils, pictogrammes, langues, parcours Hifz, sauvegarde et restauration restent à recevoir. |
| BOOX physique | NON TESTÉ. Réserve non bloquante pour un APK test selon l'actualisation. |
| Ressources du packaging privé | PASS en préparation locale. Le script de vérification a compté dix ressources privées validées et 6 236 pistes Husary. Empreinte SHA-256 agrégée du manifeste audio `c8b4ed7f99ce670dc20e2cd79768628b4d9667a512e808cc636422797e800da2`. Empreinte de la liste de contrôle fournisseur `ee31d0ace18d5f24b21989e9ab60085c357d70c41d18130f18d7000a49e2decf`. |
| Packaging privé, installation et signature | BLOQUÉ. Les ressources et l'audio ont été préparés dans l'espace personnel. Cet espace manque de la chaîne Android, d'une clé SDK autorisée et de l'espace disque nécessaire à cette chaîne. La campagne interne GitHub utilise sa clé pour assembler et exercer la variante interne et supprime ses APK temporaires. Le packaging privé et ses entrées restent locaux conformément au mandat. |

### Campagne Android groupée

Le [job Android 153415586611](https://github.com/applicreation0-web/quran-hafidh/actions/runs/49795855630/job/153415586611) a terminé ses sept essais à `11ec026e097b98982a86e383d9b522cb09d24f12` sur Pixel 6 émulé x86_64, Android 35. Fatiha est une récitation Husary continue. Pour les autres folios, les pistes Husary d'origine par verset ont été réunies dans l'ordre de la page, avec une seule prise PCM par essai. Les lignes portent sur une récitation de référence par condition, transmise au SDK par le pont PCM Android. L'instrumentation vérifie pour chaque coordonnée QCF que la reconnaissance native et le dévoilement concordent. Elle vérifie aussi le nombre de neutres et la sérialisation dans le registre des deux modes. La réussite du job confirme ces assertions techniques, indépendamment de la couverture.

| Page / extrait | Tolérance | PCM (s) | Dévoilés / attendus | Événements natifs | Sauts natifs | Mots sans événement | Remplacements consonne / voyelle | Autres diagnostics natifs | Dernier mot | Arrêt → accusé (ms) |
|---|---|---:|---:|---:|---:|---:|---:|---:|---|---:|
| 1 · Fatiha | Facile | 56,816 | 27/29 | 29 | 2 | 0 | 0 / 0 | 1 | Oui | 215 |
| 1 · Fatiha | Normal | 56,816 | 27/29 | 29 | 2 | 0 | 0 / 0 | 1 | Oui | 516 |
| 1 · Fatiha | Difficile | 56,816 | 8/29 | 8 | 0 | 21 | 0 / 0 | 0 | Non | 101 |
| 14 · Baqarah | Normal | 309,107 | 121/121 | 121 | 0 | 0 | 0 / 0 | 39 | Oui | 148 |
| 48 · Baqarah 2:282 | Normal | 338,442 | 124/128 | 128 | 4 | 0 | 0 / 0 | 21 | Oui | 167 |
| 77 · Nissa | Normal | 363,964 | 139/139 | 139 | 0 | 0 | 2 / 0 | 48 | Oui | 193 |
| 604 · Ikhlas, Falaq, Nas | Normal | 110,837 | 15/58 | 15 | 0 | 43 | 0 / 0 | 0 | Non | 134 |

- Les deux sauts de la Fatiha en Facile et Normal retombent sur `1:3:1` et `1:3:2`. Sur la page 48, les quatre sauts tombent sur `2:282:17`, `2:282:74`, `2:282:78` et `2:282:112`. En Difficile, les 21 mots sans événement de la Fatiha restent neutres jusqu'au dernier mot. Aucun saut d'alignement ne devient une omission confirmée.
- Sur la page 604, les 15 mots dévoilés appartiennent à la première sourate. Les 43 autres mots restent sans événement natif et sont repris dans le registre neutre. Le transport initialise le calculateur sur la première sourate. Le calculateur suit la sourate active et le passage continu aux suivantes reste à raccorder. L'amont fournit une recherche bornée à la page et une procédure de reprise du calculateur dans `doc/HANDS_FREE_PAGE_REANCHOR.md` à la révision épinglée. Aucun seuil ni calcul du fournisseur n'a été changé. Le chemin des reprises arrière et des passages similaires reste à recevoir.
- Les deux remplacements consonantiques de la page 77 sont des alertes natives sur une récitation de référence. Aucun remplacement de voyelle courte n'a été émis dans ces sept essais. Les trois familles restent sans mesure de détection ou d'erreurs manquées sur des défauts volontaires humains annotés. Les alertes natives sur référence sont à distinguer d'un taux de fausses alertes validé. Les autres diagnostics natifs indiqués dans la table ne sont pas un score par famille essentielle.
- Les délais de fin sont mesurés après l'arrêt explicite du flux PCM. Le délai de dévoilement, l'ouverture du bilan, la relecture et les percentiles reproductibles restent NON TESTÉS. Les profils Facile et Difficile hors Fatiha et les prises micro réelles restent également NON TESTÉS.

### Décision de remise

NO-GO pour l'APK test 75 quasi final. La compilation et le registre de la variante interne ont passé les contrôles ci-dessus. Il reste à raccorder le franchissement des sourates avec les fonctions amont pour poursuivre la réception de la page 604, à réceptionner le parcours visible des deux modes et à vérifier une compilation privée installable avec les ressources déjà préparées. Les preuves acoustiques de défauts volontaires dépendent de prises humaines annotées. La couverture native partielle d'une prise, l'absence de découpe Husary au mot et l'absence de BOOX physique ne fondent pas ce NO-GO. Aucun APK privé, certificat, empreinte APK ni capture du candidat n'est disponible pour cette remise.

### Actualisation de la réception à deux tolérances

Haafidh expose Facile et Normal, avec Normal comme valeur par défaut et comme valeur effective après lecture d'une ancienne préférence Difficile. La qualification de l'application porte exclusivement sur ces deux réglages. La ligne Difficile du tableau précédent est une mesure historique. Le profil de familles conserve sa commande indépendante.

Le transport change de sourate après le dernier mot reconnu de la sourate active et soumet au même calculateur les tokens déjà décodés qui suivent cette position. Les métadonnées acoustiques du SDK et les coordonnées restent associées à ces tokens. Le lot final attend aussi les transitions déclenchées pendant le vidage. En fin de prise, un seul réancrage arrière de deux ou trois mots est proposé par la recherche native, à condition d'obtenir une correspondance unique dans le passage. Le calculateur conserve la décision de reconnaissance et les diagnostics. Une coordonnée déjà reconnue reste dévoilée. La nouvelle campagne cible la Fatiha et la page 604 sur les deux réglages. Les contrôles apprenant sur le candidat privé, les trois cas d'erreurs volontaires et la livraison restent à recevoir.

La [campagne ciblée 49810692170](https://github.com/applicreation0-web/quran-hafidh/actions/runs/49810692170/job/153467789183) au commit `cacfc01af4fd963a5b10bc83323c0b8988d4d21c` a compilé la variante interne et terminé les quatre prises sur Pixel 6 émulé, Android 35. L'analyse et les tests Dart passent. Le job fournisseur conserve son échec amont préexistant.

| Folio | Tolérance | Dévoilés | Dernier mot | Sauts natifs neutres | Arrêt → accusé |
|---|---|---:|---|---|---:|
| Fatiha | Facile | 27/29 | Oui | 2 | 68 ms |
| Fatiha | Normal | 27/29 | Oui | 2 | 385 ms |
| 604 | Facile | 57/58 | Oui | 1 | 131 ms |
| 604 | Normal | 57/58 | Oui | 1 | 134 ms |

Les deux conditions de la page 604 ont chacune 58 événements natifs et couvrent les trois sourates de la page. `114:3:2` est le seul mot sauté par l'alignement dans les deux conditions. Les deux sauts de la Fatiha restent `1:3:1` et `1:3:2`. Les données sont des récitations Husary de référence transmises par PCM au SDK officiel. La Fatiha est continue. La page 604 utilise les pistes d'origine par verset dans leur ordre. Le test vérifie les coordonnées natives contre le dévoilement, les neutres et le registre partagé des deux modes. Zéro remplacement consonantique ou vocalique détecté dans ces quatre prises de référence. Ces effectifs ne mesurent pas la détection sur erreurs volontaires.

Le franchissement multisourate est PASS au niveau du transport et du registre sur cette page, aux deux tolérances. Les reprises orales de deux ou trois mots, les trois cas volontaires annotés, la correction bloquante actionnée à l'écran et la concordance frise/Mushaf/bilan restent NON TESTÉS sur un candidat privé dans les deux modes. Le moteur laisse les sauts ambigus en vérification neutre. L'assemblage privé reste bloqué dans cet environnement en l'absence de chaîne Android locale et de clé SDK privée autorisée. L'APK de la variante interne a servi à la campagne et ne constitue pas un candidat privé. BOOX physique NON TESTÉ, avec réserve non bloquante. Aucun APK test 75 quasi final remis.

### Finalisation fonctionnelle et assemblage privé

Le moteur et le calculateur sont acceptés par l'actualisation. Les preuves acoustiques antérieures sont conservées. La branche ne déclenche plus de qualification acoustique pour cette finalisation. Le contrôle Android utilise des rapports de test déterministes afin de vérifier le tableau de bord partagé, le compteur distinct des vérifications neutres, la mise à jour après résolution et les deux identités de session. Ces données servent uniquement au contrôle fonctionnel. La frise du code 75 se place à droite sur les deux parités de page. La relecture distingue un mot accepté d'un mot qui reste à vérifier.

La filière reprise comprend le module Android préparé par `integration/code75-carryover/stage_android.sh`, la clé officielle locale de développement pour `com.quransafeguard.hifz.tajweedformer75` et le packaging personnel avec les dix actifs historiques et l'audio Husary validé. La procédure historique de transfert d'un squelette public non finalisé ne transporte ni données privées ni clé. La clé configurée dans GitHub Actions sert à assembler la variante interne du contrôle fonctionnel. Le runner n'exporte aucun APK de ce contrôle. Le nouveau workspace ne contient ni clé officielle locale, ni la chaîne Android/Flutter pour l'assemblage personnel. Le candidat privé reste bloqué. Aucun artefact installable de livraison n'a été produit.

### Reprise finale du mandat e6d9dbd1

La campagne 49854624904 a échoué avant l'installation sur un HTTP 429 de Maven Central pendant la résolution Kotlin du module Flutter. Après consultation des journaux, le contrôle ciblé [49856052419](https://github.com/applicreation0-web/quran-hafidh/actions/runs/49856052419), à `7480b3bd`, a compilé la variante interne et terminé la suite JVM ainsi que deux tests instrumentés Android. Le moteur, les diagnostics et les seuils restent ceux des preuves précédentes. Aucun nouveau contrôle acoustique.

| Contrôle | Résultat et portée |
|---|---|
| Tableau de bord, compteur et bilan | PASS sur variante interne avec rapports déterministes injectés par le test. Le compteur distingue deux défauts et une vérification neutre, puis affiche zéro après traitement. |
| Lecture masquée et Révision active | PASS sur les deux activités réelles. Un défaut apparaît au mot QCF exact et à droite dans la frise. Le mot sauté est encadré séparément et absent de la frise des défauts. Passage bloqué jusqu'à résolution des deux éléments, puis les marques disparaissent et le verrou se lève. |
| Captures | Deux captures Android dans [haafidh75-ecrans-fonctionnels](https://github.com/applicreation0-web/quran-hafidh/actions/runs/49856052419/artifacts/17029705246). Les données déterministes appartiennent au seul APK de test instrumenté. |
| Réception restante | Micro de relecture, activation et écoute privées, mise en veille, feuilletage RTL complet et migration restent à vérifier sur l'APK privé. Les contrôles précédents de calendrier et de projection restent acquis dans leur périmètre. |

Le circuit historique est confirmé par les branches `staging/haafidh-200-private-signing` et `sign/haafidh-210-offline-v2`. Ce dernier signe les métadonnées v2 du binaire exact sans recevoir le corpus. L'[artefact de transfert chiffré du code 70](https://github.com/applicreation0-web/quran-hafidh/actions/runs/49187510781/artifacts/16707306261) est encore accessible. Le workflow qui l'a produit exclut les données privées et l'audio, et fige le paquet historique au code 70 avec Al-Heekma. Il ne contient pas l'activation du code 75. Le contexte historique situe la configuration Quran Lab dans un Codespace. La consultation de Codespaces demande une connexion GitHub dans la session disponible. Le staging des 6 236 pistes précédemment vérifié n'est pas présent dans le workspace courant. L'autorisation SDK pour le package distribué reste à vérifier dans l'espace privé. Aucun APK test 75 installable remis.

### Filière historique 73 et 74 et reprise du packaging

- Code 73 : [transfert CMS 49543416313](https://github.com/applicreation0-web/quran-hafidh/actions/runs/49543416313) puis [signature détachée 49549291767](https://github.com/applicreation0-web/quran-hafidh/actions/runs/49549291767).
- Code 74 : [transfert CMS 49608607415](https://github.com/applicreation0-web/quran-hafidh/actions/runs/49608607415) puis [signature détachée 49610762772](https://github.com/applicreation0-web/quran-hafidh/actions/runs/49610762772). Le workflow de signature vérifie le certificat historique et l'empreinte du signedData du nouvel APK.

Le pack Husary historique local a été retrouvé. Les 6 236 entrées ont été lues et vérifiées face au manifeste SHA-256 `c8b4ed7f99ce670dc20e2cd79768628b4d9667a512e808cc636422797e800da2`, identique à la preuve antérieure. Le code 64 signé a été récupéré et vérifié avec les outils Android historiques. Son package est `com.quransafeguard.hifz`. Son certificat SHA-256 est `66adc4f0dcf70d716a8050fd4b0195266307576aa2f9bd54c9cbf2851a330e14`. Les dix ressources privées de cet APK correspondent à l'inventaire attendu.

La filière du code 75 reprend la compilation Actions d'une entrée sans signature, le même destinataire CMS, l'ajout hors CI de l'audio et des ressources du code 64, puis la signature du contenu exact. L'entrée préparée pour le package historique a versionCode 75. Elle ne contient aucune activation. L'assemblage hors CI `scripts/assemble_code75_private_offline.py` accepte le code 64, l'archive Husary existante et un fichier d'activation Quran Lab autorisé pour le package historique. Il produit uniquement l'APK privé aligné à soumettre au circuit de signature détachée. Aucun Codespace requis. Une signature d'un code précédent est inapplicable au nouveau binaire.
