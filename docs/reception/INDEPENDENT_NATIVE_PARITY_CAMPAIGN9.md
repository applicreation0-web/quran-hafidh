# Réception indépendante — campagne 9
Base 3056c05b2ec3db252c9db707c3c029298b35d9b2, run 48992554952, job 150690216842, artefact preuves 16624828369.
Compilation, paquet, JVM : succès. Android : échec sur le nouveau test acoustique à la ligne 103, Omitted ayah 95 must stay masked. Ne pas supprimer ni assouplir le test.
Preuves heekma-corpus.json lues depuis le ZIP de réception :
| Cas | Mots live | Mots finaux | Rapports finaux | Signalement saut live |
|---|---:|---:|---:|---:|
| Silence |0|0|0|0|
| 2:83–84 |41|44|0|0|
| Saut 2:111 |33|34|1|1|
| 2:94–97, trois reprises |67|69|0|0|
| Répétition 2:83 |31|43|0|0|
| Saut volontaire 2:95–96 |35|35|0|0|

Dans le saut double, le seul mot révélé à tort est 95:1. Dans la même trame, le natif a signalé tajweed/replace et wrongUnits=11 sur ce mot, delete sur les 8 autres mots de 95 et les 25 mots de 96, puis correct sur les premiers mots de 97. Le bilan natif marque 95:1 incorrect, avec trois unités disputées. Ne pas déduire un mot effectivement récité de la catégorie tajweed seule.
Correction 02f317d : retenir avant projection le candidat phonétique ambigu uniquement si le compteur natif des unités disputées couvre au moins la longueur du mot et que toutes les autres unités-mots du même verset ont une opération native delete. Ce n'est pas une preuve acoustique ni une règle religieuse : retenue de dévoilement prudente. Le mot retenu contribue au signalement incertain borné; il ne devient pas une faute confirmée. Aucun nouvel alignement live. Relecture structurelle des six traces C9 : un seul candidat, 95:1, les cinq autres scénarios inchangés. La vérification de l'implémentation Dart et du rendu reste à faire.
Répétition : 84:6 récupéré en C9; 84:15 encore masqué alors que verdict natif final correct. a05586d récupère seulement le dernier mot du verset si verdict final correct, couverture native, ancre insert live, absence de delete/substitution live et voisin précédent observé. Test dae7a0f. 
33bd59f renforce le test du saut double : aucun mot de 95 ou 96 révélé live/final, les deux bornes récitées reconnues et un seul signal incertain live. 
Limites : l'alignement natif lui-même peut se tromper; parité physique, reprise spontanée 2–3 mots, correction des substitutions isolées, phonétique et sévérité non qualifiées. Aucun changement moteur officiel. A/B Work inchangées. Le prochain run doit vérifier ce lot; pas d'affirmation de réussite avant preuves.
