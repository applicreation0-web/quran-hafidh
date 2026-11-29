# Dossier de préqualification — relais Work (15 h)
    
Point d'étude : 29 novembre 2026, branche work/haafidh-200-universal. Référence historique immuable fe271ca6c3dff7b9e31ca5b0a2801c9fece3be0c. Candidat étudié 480556e09f595bb5d9e4e087f500d780a7b86b99, successeur requis pour les deux contrats source. Version 2.0.0, code 63, package com.quransafeguard.hifz. Ce dossier n'est ni une qualification finale ni une autorisation de publier.

## Preuves et limites
- CI 46250550943 entièrement réussie sur 6d608ead : 22 exécutions instrumentées API 35 (2 mise à jour, 14 téléphone, 3 formats supplémentaires x2), 6 API 26, tests JVM et source ; artefacts 15306421794 et 15306186801. Le cas de maintien suspendu a réussi. Ne pas étendre cette preuve aux commits ultérieurs sans rejeu.
- CI 46251637097 sur 480556e : API 26 compilée et 6 tests réussis ; API 35 bloquée par deux assertions source sur les libellés. La nouvelle campagne doit être verte avant gel.
- 1093 empreintes journalières M8R identiques, sur les horizons 180/365/548 jours, dans le périmètre JVM exercé. Les 604 folios QCF et arbres de ressources historiques comparés restent identiques.
- 148 fichiers Java, 117 XML, 14 classes d'activité recensés. 282 entrées de ressources pour chacune des trois langues, mêmes identifiants et paramètres de formatage indexés ; la présence d'une ressource ne prouve pas son utilisation. Inventaire des 16 familles de surfaces dans inventaire.md.
- Mémorisation libre, Similitudes, Correspondances et PDF Maududi utilisent encore un contexte Android ordinaire. Localiser les écrans et dialogues avant gel ; vérifier les helpers Ui, audio et WebView. Les anciennes chaînes de reçus ne doivent jamais devenir des clés de décision.
- Export V3 : cinq stores lus successivement ; risque de snapshot incohérent en présence d'écriture concurrente à vérifier, non prouvé par reproduction. Restauration avec journal et rollback. Le sélecteur SAF est une importation/exportation manuelle, pas une synchronisation automatique Drive. Aucune preuve d'un worker Drive ou d'un merge sûr. Concevoir les conflits, tester interruptions, révisions concurrentes, suppression et reprise ; ne pas utiliser le dernier timestamp comme arbitrage des acquis. Séparer sauvegarde, restauration explicite et synchronisation. Définir la gestion des réglages, reçus immuables, brouillons et preuves physiques ; refuser une fusion ambiguë. Préserver V3 et interdire toute perte ou double crédit.
- Consultation : sources et droits dans consultation.md ; valider l'identité bibliographique, la correspondance des 6236 versets, les segments groupés et notes, les mutations d'import et la conservation du pack actif. Aucune source privée sur GitHub/CI. L'absence d'un corpus ne doit pas être masquée par un remplacement.
- Wolof : terminologie.md contient propositions, sources et questions ouvertes ; validation humaine indispensable. Pas de validation linguistique inventée.
- BOOX physique, sauvegarde privée originale et environnement de signature historique indisponibles dans cette session. Les émulateurs n'établissent pas le ghosting ni la migration signée réelle.

## Portes avant audit final
1. Geler un SHA testé et fournir inventaire exhaustif et matrice exigences/preuves/restes. Pas de bug critique connu laissé volontairement à Work.
2. Terminer le découplage des libellés, l'universalisation, les profils et les régimes ; couvrir les six transitions FR/EN/WO sur les états sensibles.
3. Terminer les études linguistiques et bibliographiques, contrôler les droits et préparer les validations externes.
4. Finaliser le design, tester les surfaces et états, 320 dp, smartphone, tablette et BOOX émulé, 100/150 %, portrait et paysage pris en charge ; mesurer le folio fixe, contraste et cibles.
5. Vérifier les migrations V3, snapshots cohérents, conflits et résilience ; ne jamais faire passer SAF pour Drive automatique.
6. Rejouer JVM, source, API26/35 et comparaison historique ; tests de mutation isolés, preuves datées, restauration réelle et confidentialité en environnement privé.
7. S'assurer de la disponibilité des éléments externes : backup original, BOOX, relecteur wolof, droits, clé historique dans environnement privé. Aucune donnée privée sur GitHub, y compris journal et preuves de migration.

## Audit contradictoire dans Work : enveloppe indicative 15 h
| Temps | Contrôle | Sortie |
|---:|---|---|
| 1 h | Reprise du SHA et contrôle des prérequis | Inventaire et preuves vérifiés |
| 3 h | Moteur, profils, règles, endurance et mutations | Rapport non-régression événementielle |
| 2 h | Migration réelle et confidentialité des stores | Comparatif privé avant/après |
| 2 h | Écrans, ergonomie, captures et accessibilité | Rapport visuel |
| 2 h | Trilinguisme, validation humaine et stress | Glossaire et rapport linguistique |
| 1,5 h | Corpus, provenance, droits et inspection des actifs | Registre d'autorisations |
| 2 h | BOOX physique et synchronisation inter-appareils | Rapport réel et conflits |
| 1,5 h | Qualification, certificat et mise à jour privée | GO/NO-GO, signature uniquement si GO |
    
Les 15 h sont un budget choisi, non une garantie. Tout défaut critique ou prérequis manquant impose NO-GO, correction et rejeu. Ne pas générer une nouvelle clé. Certificat historique SHA-256 66adc4f0dcf70d716a8050fd4b0195266307576aa2f9bd54c9cbf2851a330e14. Aucun APK officiel public ; distribution privée après contrôle de l'identité, installation en place, restauration réelle et SHA-256 de l'APK. Les 17 livrables du mandat demeurent obligatoires. Le document est une base de relais, pas l'attestation que le travail est terminé.
