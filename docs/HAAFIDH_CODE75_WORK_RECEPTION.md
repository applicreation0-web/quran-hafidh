# Réception Work du code 75

15 décembre 2026 UTC · branche `work/haafidh-210-code75-tajweedformer`.

- HEAD distant vérifié à l'ouverture : `ca980a3559d3a9217d4b384176b65236c99436c3`.
- Preuves réutilisées : 49650729132 (compilation/JVM), 49650699931 (probe SDK), 49652216748 (compilation du calcul), 49659370752 (probe SDK, 28 frontières de calibration contrôlées). Cette dernière campagne ne fournit pas de nombre vérifié de sites comparés dans les artefacts disponibles.
- Phase 0 : ingestion du mandat et vérification de l'applicabilité. La documentation publique décrit un calcul CTC sur la prise entière et la référence d'un verset. La page vitrine décrit un contrôle serveur par verset. La méthode et la calibration d'une prise de plusieurs versets restent à établir.
- Première divergence : `TajweedCaptureBridge.end()` termine la capture puis produit `V4_REPORT_NOT_READY`. Configuration de livraison privée séparée à établir.
- Lot 1 : la fin de prise V4 passe désormais par un événement dédié de capture terminée sans évaluation. Les deux modes bornent la prise au folio et affichent son état sans remise de crédit Hifz. L'observation intégrale autorise une demande d'arrêt automatique, distincte d'un verdict. Aucun scoring de page ni familial n'est encore raccordé.
- Lot 1 distant : `c6e622b782bb3859476ba2f70a5890a984b11a0c`. La campagne 49663583154 a compilé le code ordinaire puis détecté deux assertions source exigeant les anciens gardes explicites (1141 tests, 2 échecs, 3 ignorés). Correction : conserver ces gardes et ajouter les contrôles V4 indépendamment. La campagne SDK 49663583142 a réussi le test d'échantillon et de transport.
- Lot 2 : la parité CTC vérifie valeurs, alternatives, sélection et quatre presets sur 299 sites (29 cas : 21 réemplois de heads, 8 calibrations modifiées, 4 cas opt-in vérifiés avec la politique Haafidh validée uniquement). Exécution JVM locale : 19 tests réussis, avec SHA-256 fournisseur vérifié. Chaque contexte c24_l72, c24_l256 et c8_l64 garde 20 cas à exécuter avec des heads CPU vivants. Les mesures annexes restent hors couverture.
- APK privé : configuration locale distincte versionCode 75 ajoutée avec isolation des variantes et vérification exacte du corpus et de Husary. Les 10 actifs privés extraits du code 64 signé sont tous conformes à l'allowlist SHA-256. Le pack disponible en bibliothèque contient 152 versets. Le corpus canonique amont complet compte 6 236 fichiers et son archive fait 2 754 114 993 octets. L'espace libre de cette session (3,2 Go) ne permet pas de garder l'audio déployé et ses copies de construction. Le secret Actions existant reste utilisable pour les probes. Une disponibilité locale autorisée de la clé, la signature test reconnue, l’espace du build complet et la validation apprenant restent à prouver. Aucun APK privé construit.
- Dépendances locales : pas de SDK Android, Gradle ou `local.properties` dans le checkout. Corpus privé non stagé. Le dépôt public permet les probes de compilation et SDK sans publication de binaire.
- Reprise : récupérer le HEAD distant, vérifier le diff puis examiner `TajweedCaptureBridge.end()`, `VoiceInference.Callbacks` et leurs consommateurs. Vérifier la portée des vecteurs et les mécanismes de staging existants.

| ID | Mode | Environnement | État | Contrôle | Preuve / limite |
|---|---|---|---|---|---|
| A01 | Lecture masquée | Candidat privé | NON TESTÉ | Activation et renouvellement autorisés, partage audio désactivé; aucun fallback | Réception à exécuter |
| A01 | Révision active | Candidat privé | NON TESTÉ | Activation et renouvellement autorisés, partage audio désactivé; aucun fallback | Réception à exécuter |
| A02 | Commun / spécifique selon contrôle | Candidat privé | NON TESTÉ | Référence/calibration signées, contexte réel par prise, 38 unités et géométrie vérifiée | Réception à exécuter |
| A03 | Commun / spécifique selon contrôle | Candidat privé | NON TESTÉ | Vecteurs officiels : valeurs, alternatives, égalités, seuils, variantes, couverture mesurée | Réception à exécuter |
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
| B01 | Lecture masquée | Candidat privé | NON TESTÉ | Analyse page entière documentée; reprise/arrêt partiel traités sans faux verdict | Réception à exécuter |
| B01 | Révision active | Candidat privé | NON TESTÉ | Analyse page entière documentée; reprise/arrêt partiel traités sans faux verdict | Réception à exécuter |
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
| C10 | Commun / spécifique selon contrôle | Candidat privé | NON TESTÉ | Démos Quran Lab : observation/documentation distinctes; pédagogie adaptée, pas serveur | Réception à exécuter |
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
| P01 | Commun / spécifique selon contrôle | Candidat privé | NON TESTÉ | Checkpoint distant régulier, SHA stable/WIP, preuves et commandes de reprise | Réception à exécuter |
