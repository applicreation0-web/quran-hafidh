# Haafidh 2.1.0 code 73 — contrôle de clôture

Mandat utilisateur du 15 décembre 2026. Campagne 49480674680, workflow 2c4c5e74969f54441eae32de4ad7e22bca175b53, source qualifiée ciblée 1c53b104b9f6a0a74e37453c5abd28268111d26a.

Ne pas interpréter une campagne verte comme une réception finale. Contrôler ses résultats et ses images, corriger uniquement les écarts démontrés, qualifier toute modification finale avant assemblage et signature. Ce document ne modifie pas le code exécuté ni le workflow en cours.

## Fond : tableau de bord, pas un deuxième moteur
- Heekma officiel épinglé, modèle et réglages natifs inchangés. Aucun score inventé, règle de Waqf, second moteur ou traitement acoustique supplémentaire.
- Dévoilement indépendant du filtre. Mot reconnu et couvert : visible même avec une faute phonétique. Pas de dévoilement anticipé, pas de régression à l'arrêt, à la reprise ou au changement de page. Si la couverture native finale retire un mot pourtant lu, examiner le signal natif et la preuve, sans falsifier la couverture.
- Essentiel : seulement signaux majeurs suffisamment étayés (consonne, voyelle courte, Shadda), accord du même mot, catégorie, opération et symboles natifs en direct et en final ; omission critique avec preuve native suffisante et sans contradiction. Une substitution de mot insuffisamment étayée n'est pas une faute certaine. Ne pas promouvoir une erreur de phonème en erreur lexicale.
- Tajwīd : mêmes exigences de prudence, catégories secondaires natives additionnelles. Intégral : diagnostics finaux bruts, jamais présentés comme une certitude acoustique.
- Silence, répétition, interruption, début/fin de récitation, signal contradictoire ou mal localisé : aucune alerte Essentiel inventée. Aucun diagnostic douteux ne doit alimenter une aide future.
- Les essais PCM Hussary, saut contrôlé et répétition sont des preuves ciblées, non une garantie universelle ni une réception physique BOOX. Vérifier également que les cas positifs restent affichables ; les fixtures de callback ne démontrent pas la précision acoustique.

## Forme : vérifier les captures et le parcours
- Mot reconnu avec faute majeure retenue : visible et hachuré. Substitution critique établie : gris uniforme seulement si le mot est visible. Omission établie : mot masqué et symbole latéral. Doute : ni marque ni voyant en Essentiel ; en Intégral, distinguer explicitement les signaux douteux des alertes retenues (pointillés ou autre convention existante, sans ajouter de nouveau langage visuel).
- Point d'audit particulier : FULL accepte les diagnostics bruts, tandis que NativeRecitation crée des rapports SIGNALLED et que le rendu utilise le verdict du journal pour choisir le hachuré ou les pointillés. Vérifier et corriger si nécessaire cette divergence uniquement dans la présentation ; ne pas réécrire les signaux natifs ou les verdicts persistés pour un besoin d'affichage.
- Compteur, frise, liste, sélection, ancrage QCF et surlignage doivent être cohérents et utiliser les mêmes alertes. Pas de doublons, pas de chevauchement ni glyphes coupés ; contrôle des lignes mixtes, voyelles, Shadda, Madd, Ghunnah, Qalqalah, Ikhfāʾ, sur les cinq profils testés et FR/EN/WO. Photos réelles d'émulateur avec frise stabilisée, non images inventées. Distinguer émulation BOOX et appareil physique.
- Lecture masquée et révision active, multipage, sens arabe, micro, pause/veille/reprise, arrêt, ouverture/fermeture du bilan, réécoute Hussary locale, relecture corrective, validation, disparition de l'alerte et absence de crédit Hifz non autorisé. Vérifier l'absence de conservation audio utilisateur ; examiner la règle historique de réinjection versus le comportement sessionOnly actuel, ne pas annoncer un mécanisme non prouvé.
- Conserver identité Patrick Hand, crème/noir, 23 pictogrammes historiques et disposition. Pas de refonte.

## Réception
- Examiner résultats JVM, instrumentation, corpus JSON et captures du dernier SHA exact.
- Contrôler les acquis Hifz, calendrier, sauvegarde/restauration et migration ; réutiliser preuves valides lorsque le périmètre est inchangé.
- Corriger uniquement les écarts de fond ou de forme effectivement constatés. Relancer les contrôles ciblés et les portes de qualification nécessaires sur le code modifié. Pas de cycle exploratoire.
- Assembler avec les ressources privées autorisées, signer l'APK exact avec le certificat historique, vérifier package com.quransafeguard.hifz, version 2.1.0 code 73, certificat, empreinte, intégrité, puis livrer. Aucun APK signé ancien ne vaut preuve pour le nouveau code.
- Consigner les limites, notamment les défauts de reconnaissance inhérents au moteur et l'absence de preuve physique BOOX si celle-ci n'a pas été réalisée.
