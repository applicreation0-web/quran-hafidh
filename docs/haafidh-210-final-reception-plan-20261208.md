# Quran Haafidh 2.1.0 / code 65 — Plan de clôture consolidé, 8 décembre 2026

Point de reprise : 5a03ffeaa685424593a1866f245c846c0aefdd79. Branche work/haafidh-210-dual-engine-integration. Ne pas réinitialiser la branche ni modifier la branche de signature historique.
Les nouvelles demandes utilisateur concernant la continuité après veille et la simplification de Lecture sont bloquantes pour la livraison.

## Preuves déjà acquises et limites
- 48142404252 : intégration Android des deux moteurs, références phonétiques gzip intactes, test acoustique public témoin/substitution 2:110 hors ligne réussi.
- 48142404155 : trois jobs de non-régression réussis, sur le commit précédent.
- 48146133837 et 48146133900 : campagnes du nouveau périmètre multipage en cours au moment de la rédaction ; ne pas les déclarer validées avant résultat.
- Le multipage actuel traite une prise complète clôturée (100 versets, 3000 mots, WAV <=32 MiB). Ce n'est pas encore un déclenchement automatique de Zipformer en fin de chaque page.
- Aucune preuve suffisante de qualification généralisée des catégories phonétiques, de performances physiques BOOX, de corpus audio intégral ou de signature du nouveau candidat.

## P0 — Continuité de tous les exercices et Lecture
Constat source : HifzSessionActivity.onPause arrête le contrôleur vocal et efface la projection structurée ; StudyReaderActivity.onPause arrête aussi la reconnaissance ; HifzAudioDialog détache le lecteur lors de la pause. Le fichier PCM peut être conservé sans que la progression visuelle et la session soient restaurables.
- Préserver les exercices structurés (Sabqi, Itqan, consolidation, révisions, renforcement selon modes équipés), révision active et Lecture libre.
- Exploiter la suspension native de la capture et le drainage des trames ; libérer le microphone en arrière-plan. Aucune réactivation sans action explicite.
- Restaurer passage, page, masque, projection exacte, état de répétition, preuves et enregistrement ; distinguer pause/reprise en mémoire et recréation complète du processus. Pour cette dernière, récupération durable atomique et reprise au dernier point fiable (ou réancrage vérifié si le SDK ne peut pas restaurer son état interne), sans inventer de verdict ni effacer la prise.
- Conserver identité de la file de lecture Hussary, verset et position temporelle ; reprendre volontairement, pas d'écoute ou capture simultanées. Utiliser le lecteur existant.
- Tester écran verrouillé, veille prolongée, retour, appel, rotation/recréation, arrêt forcé, interruption pendant préparation, capture, drainage, rapport et lecture audio. Aucun double crédit, aucune perte d'acquis ou répétitions.
- Ne jamais modifier les algorithmes officiels, ni contourner les verrous de dévoilement. Les modifications nécessaires aux hôtes UI doivent être explicitement auditées et épinglées dans le garde-fou.

## P0/P1 — Lecture simplifiée
Une seule rubrique Lecture, trois usages : normal (texte visible, Tafsir, traductions, Amorces, Hussary), masqué (repères, dévoilement manuel, écoute facultative), masqué avec reconnaissance (Tilawa en direct, Zipformer en correction différée). Garder pictogrammes Lucide, Patrick Hand, crème/noir, disposition BOOX. Aucun nouveau menu superflu, aucun lecteur concurrent.
- Simplifier commandes, états et transitions ; le changement de masque/navigation ne doit pas perdre une prise ou imposer un second tap incompréhensible.
- Découpler le masquage du besoin de reconnaissance : masquage manuel utilisable seul ; vérifier géométrie exacte et comportement si ressources absentes.
- Traiter les versets traversant une page et les transitions de sourates, respect du sens RTL ; ne pas prétendre couvrir les portions non réellement reconnues.
- Relecture et historique des prises, correction facultative. Aucune mutation des acquis, du planning, des crédits ou des compteurs du Parcours Hifz.
- Confirmer les erreurs avant toute entrée dans Fragilités. Aucun signal expérimental non qualifié n'est automatiquement retenu.

## P1 — Qualification vocale et multipage
- Valider le nouveau transport canonique multipage sur vrais enregistrements, géométrie et prise scellée ; contrôler erreurs de page, versets chevauchants, pages discontinues, limites du moteur, interruption et ressources.
- Déclenchement automatique à la frontière de page uniquement avec une preuve fiable du périmètre audio/référence, aucune coupure temporelle inventée. En cas de récitation continue sans frontière certifiée, conserver le traitement différé après clôture et documenter cette limite ; jamais d'interruption de Tilawa ni de concurrence non qualifiée.
- Qualification séparée des substitutions de lettres, voyelles courtes, Madd, Ghunnah, Qalqalah : vrais témoins corrects et erreurs annotées, voix et rythmes variés. Mesurer précision, rappel, faux positifs, erreurs de localisation ; n'activer que catégories démontrées. Aucun entraînement ni heuristique acoustique artisanale ; moteur upstream inchangé.
- Confirmation des Fragilités : lecture seule en cours de révision active, bilan final, confirmation individuelle et sélection explicite, rejet, cas incertains ; vérifier réouverture et persistance, assistance trois séances distinctes, absence de compteurs automatiques. Maintenir une distinction entre signal phonétique expérimental et erreur retenue.
- Comparaison à Voice Lab 0.7.1 : mêmes corpus et conditions ; 5/10/20 pages, latence du dévoilement, mémoire, CPU, consommation, temps d'inférence, vitesse variable, silence/bruit, omissions/ajouts, autocorrection, relecture Hussary sans recapture. Tests Android et validation physique BOOX si disponible ; ne pas assimiler émulateur à appareil physique.

## P1 — Corpus audio
Vérifier réellement le pack Hussary Muallim 6236 versets, correspondance exacte, intégrité et lecture hors ligne. Réutiliser les fichiers/lecteur existants et l'import local, pas de duplication ni de gonflement inutile de l'APK. Les archives partielles ne prouvent pas la disponibilité de tout le corpus.

## P2 — Audit global et livraison
- Joker cinq semaines/an, semaine actuelle, jours sautés sans pénalité, passages, reports, validation, reprises, changement d'année, révisions et compteurs historiques.
- Migration de différents JSON, sauvegarde/restauration, données privées, 604 pages QCF, langues FR/EN/WO, profils BOOX/smartphone/tablette. Pas de refonte visuelle ; contrôle de la fonctionnalité des commandes et masques sur les profils.
- Audit contradictoire unique, preuves de tests et anomalies réellement corrigées. Vérifier réseau absent, permissions, audio privé, ressources officielles, taille APK, intégrité des packs et absence de fuite.
- Assemblage privé du code 65 version 2.1.0, signature certificat historique, vérification cryptographique, test de mise à jour depuis code 64 préservant l'intégralité des données, livraison APK officiel.
- Ne pas livrer un candidat expérimental comme version officielle. Toute limitation ou catégorie non qualifiée doit être explicitée.

Ordre : P0 continuité, Lecture simplifiée, multipage/fin de page, qualification phonétique, Fragilités/corpus, stress conjoint, audit global, signature/livraison. Les campagnes déjà lancées peuvent être réceptionnées sans recommencer les travaux validés.
