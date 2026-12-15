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
