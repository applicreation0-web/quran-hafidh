# Réception indépendante — parité Al-Heekma — 12/12/2026

## Références immuables
- A : `3e9ac3af94860204d647903caa6a588d50897538`, run 48987524667, job 150674332464, CI succès, preuves 16623470848.
- B : `7dc8b68deda4303b0d24e425893c2900997b234e`, run 48989662749, job 150681049530, Android succès, JVM échec (1075 tests, 1 échec, 1 ignoré). Preuves 16623978925.
- Les deux branches Work et la sauvegarde A sont conservées intactes. Branche indépendante issue de B.

## Mesures réellement extraites des deux heekma-corpus.json
Même flux PCM injecté au pont, émulateurs; ni mesure de latence au pixel ni validation de micro physique. Temps processingMs, pas latence de prononciation.
| Cas | A ms | B ms | Mots finaux A/B | Mots live A/B |
|---|---:|---:|---:|---:|
| Silence |331|300|0/0|0/0|
| 2:83–84 |10784|9627|44/44|41/41|
| Omission 2:111 |6753|6073|34/34|33/33|
| Page 15, trois reprises |14035|12278|68/69|66/67|
| Répétition naturelle 2:83 |17744|15779|42/42|31/31|

B gagne 10,1–12,5 % sur les quatre cas parlés, sans dégradation de couverture finale dans ce corpus. Les deux branches manquent 2:84 mots 6 et 15 après répétition, par rapport au cas sans répétition. B signale nativement 84:6 tajweed/delete et 84:15 normal/insert; verdict final natif pour 84:15 correct. Les 18 mots du verset volontairement omis 2:111 reçoivent tous un callback native completed avec opération delete (14 tajweed, 4 normal), et aucun ne se dévoile. Ne jamais confondre completed avec mot effectivement prononcé. A émet un checker live sur ce saut, B aucun; B conserve un rapport incertain à la fin.

## Corrections indépendantes
- f049f7b : protéger tous les mots du groupe d'omissions confirmées, pas uniquement son ancre; ne pas retirer une observation sur une incertitude seule.
- 9a60e82 : ne pas assimiler ancre d'insertion à erreur lexicale du mot ancré; le code officiel withPosition perd isWordRepeat. Conserver la donnée native pour diagnostic.
- cf39936 : scénario page 15 avec 95 et 96 omis, vérifier les coordonnées live et finales.
- c65f768 : conserver les données natives finales détaillées dans l'événement diagnostic local, sans journalisation de signaux phonétiques non qualifiés.
- 4b53835, bda3333, 88e8b24 : reprise acceptée par runtime avant changement d'interface; ne pas annoncer la reprise si refus.
- 9b6a9ac : mettre à jour VoicePauseAndOutlineContractTest (ancienne chaîne de libération du micro ligne 14 incompatible avec les nouveaux effets audio); vérifier explicitement libération effets, micro, publication pause dans cet ordre et maintien des ACK.
- 233edee : restaurer le signalement incertain live d'un groupe entier de versets omis, seulement si chaque mot a un callback natif delete et si les bornes gauche/droite sont observées. Aucun alignement supplémentaire live.
- 17a83a0 : exiger le signal live dans le test acoustique et absence sur silence/récitation correcte.

Contrôles indépendants exécutés ici : 8 simulations logiques de réconciliation/insertions, 6 de reprise acceptée/refusée, 5 replays des véritables événements B (un seul signal incertain sur le saut 2:111, aucun sur les 4 autres cas). Ce sont des projections de logique, PAS une exécution du nouveau Dart/Java ni une qualification acoustique.

## Reste à faire — ne pas dupliquer les audits A/B
1. Compiler et tester ce lot, vérifier le nouveau cas 95–96 ainsi que la réception JVM complète. Ne pas relancer l'ancien commit B simplement pour une assertion devenue obsolète.
2. Conserver le correcteur non bloquant, sans dévoiler de mots sautés ou faux mots; vérifier le retour et le Mushaf visible dans les 3 parcours.
3. Vérifier 84:6 et 84:15 sur répétition, reprendre 2–3 mots en arrière au milieu d'un verset, comparer les latences de dévoilement réelle jusqu'au rendu. Les seules mesures disponibles sont PCM injecté.
4. Comptage : le saut entier de versets est rétabli provisoirement, les substitutions/omissions isolées et catégories phonétiques ne sont pas déclarées qualifiées. Vérifier les cas négatifs annotés; ne pas transformer les gaps ou désaccords phonétiques en fautes de mémorisation.
5. Sévérité : 70/75/85 % sont les seuils natifs de relecture ciblée, non des seuils globaux de reconnaissance. Paramètre Souple par défaut, Équilibré, Strict seulement si effet fonctionnel natif démontré; pas de seuil inventé. Comparer la session originale record et runtime Sherpa 2.0.4 vs B 2.0.3 avec identité de l'APK de référence.
6. Qualification physique smartphone/BOOX, mode avion, écran éteint, audio externe, sans régression QCF/Hifz. Aucun moteur officiel modifié, aucune recherche acoustique ni nouvelle collecte. Ne pas fusionner ni livrer officiellement avant décision et qualification.

