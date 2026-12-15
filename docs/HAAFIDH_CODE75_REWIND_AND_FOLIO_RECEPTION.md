# Code 75 — autocorrection naturelle et frontières de folio

Décision utilisateur du 15 décembre 2026. Contrat de réception, pas preuve de fonctionnement.

## Référence et limites
- Code 74 qualifié à 2dd2bb824d3ca44d69d7a66bb07aa62c3ebbfe25 (campagne 49589095828, qualification émulateur). Nouveau candidat 2969417a841fb4cea79ca1423635d6471d630e64, campagne 49608549888 en cours lors de la rédaction. Voir docs/HAAFIDH_CODE74_TRANSFER_CODE75.md dans ce candidat. Ne pas adopter la branche de transfert signée/encrypted comme source de développement.
- Le candidat documente zéro verset coupé entre folios sur les 604 pages du QCF v2 exact, 54 pages multi-sourates. Reprendre ses tests corpus et la liste pageVerses ordonnée après qualification, sans importer son moteur Hikma comme second moteur. Le verset 2:282 se trouve intégralement en page 48. Un changement de sourate n'impose pas de couper le micro. Pour une édition future avec verset réellement coupé, traiter explicitement le cas avant d'autoriser un diagnostic complet.
- https://sdk.quranlab.ai/docs/feedback : V4 donne les unités entendues, positions temporelles et préfixe stabilisé. Aucun scorer livré, aucune garantie de resynchronisation/reprise sur le Mushaf. Ne jamais produire de faute à partir d'une simple comparaison du texte décodé.
- https://sdk.quranlab.ai/docs/engine : le contrôle calibré porte sur une prise complète d'un verset, depuis son début jusqu'à son arrêt. Les versets liés changent la prononciation du dernier mot du premier ; ne pas signaler de faute sur ce mot dans ce contexte. Une reprise locale peut invalider l'hypothèse de lecture linéaire du contrôle complet. Ne pas découper arbitrairement les têtes acoustiques ni appliquer les seuils à une fenêtre non couverte par la calibration. Les zones non évaluables restent neutres, jamais validées par défaut.
- https://github.com/Quran-Lab/tajweedformer-android : le SDK Android 4.1.2 documente explicitement x86_64 pour une clé de développement (CPU), en plus des ABI ARM. La campagne émulateur vérifie uniquement le SDK ; la réception BOOX réelle est distincte.

## Contrat fonctionnel
Une erreur corrigée spontanément après retour de deux ou trois mots ne doit ni être comptée deux fois ni rester dans la liste des défauts non résolus si la correction est étayée. La répétition n'est pas une faute. Le tableau de bord reste silencieux pendant la lecture. Ne pas déduire une correction de la seule répétition, du texte attendu, d'un silence ou d'un saut de position. Aucun effacement de faute non résolue sur un autre mot. Si l'alignement ne permet pas une conclusion fiable, proposer uniquement une vérification neutre ou une relecture ciblée. Un mot non évalué n'est pas un mot déclaré correct.

Les niveaux du moteur proviennent uniquement des presets effectivement disponibles et des statuts de calibration du modèle chargé. Sélection des familles indépendante du preset. Par défaut strict et les trois familles historiques sous réserve de qualification V4 ; madd seulement après qualification. Aucune catégorie expérimentale/non validée activée pour ce candidat. Ne pas inventer de seuil ou entraîner un modèle. Conserver les signaux techniques (connexion, modèle, micro) séparés des signaux pédagogiques. Pas de nouvelle palette ou de pictogrammes permanents.

## Matrice obligatoire (non exécutée au moment de ce commit)
| Cas | Résultat requis |
|---|---|
| Lecture correcte linéaire | Dévoilement sans anticipation ; aucun faux signal |
| Mot faux, reprise deux mots avant, correction réussie | Reconnaissance de la reprise ; pas de doublon ; aucun défaut résiduel pour ce mot après preuve de correction |
| Même reprise, erreur répétée | Une seule faute si l'évidence calibrée est suffisante |
| Retour de trois mots sans atteindre le mot fautif | Ne pas effacer l'erreur par simple retour |
| Passage similaire ou répétition réelle du texte | Ne pas sauter de folio ; ancrage local ou vérification neutre |
| Reprise au premier mot d'un verset ou après pause | Reprise naturelle ; pas de faute déduite du silence |
| Arrêt volontaire avant la fin | Aucun oubli inventé dans la suite non récitée |
| Dernier mot mal reconnu | Vérification neutre, bilan demandé par geste explicite ; pas de validation automatique |
| Page 48, 2:282 | Tous les mots dans leur folio ; aucune rupture inventée du verset |
| Pages 106, 221, 604 et les 54 transitions multi-sourates | Ordre exact, une capture de page, gestion du waqf et de la liaison sans diagnostic inventé |
| Veille / reprise / changement audio | Pas de perte d'exercice ni d'erreur attribuée au micro ; résultat technique explicite |
| Compteur / frise / encadré / explication | Même liste de fautes qualifiées, même filtre de familles, pas de signal redondant |

Preuves attendues : vecteurs officiels du modèle chargé, récitations propres et erreurs réelles avec reprises, métriques par famille de faux positifs et détection, comparaison code 74 / code 75 sur mêmes entrées, vérification Android et réception physique BOOX. L'absence de signal n'est pas une preuve de correction si la prise n'a pas pu être évaluée. Aucun APK test 75 présenté comme opérationnel tant que le moteur et les contrats de base ne sont pas raccordés et démontrés.

## Rectification prioritaire de l'utilisateur — 15 décembre 2026
Le mécanisme de fragilités a été supprimé. Ne pas le réintroduire dans le 75, ni les deux rappels automatiques qui y étaient associés. Utiliser uniquement la liste des défauts et leur traitement pédagogique selon les règles actuelles, sans inventer de calendrier de rappels. Le bilan ne concerne que la prise courante; une autocorrection étayée retire le défaut résiduel concerné. Cette rectification prévaut sur les mentions historiques contradictoires, y compris les anciens documents de transfert du 74. L'absence de réactivation doit être vérifiée dans le code et sur le candidat réel; cette mise à jour documentaire ne prouve pas encore la conformité du binaire.
