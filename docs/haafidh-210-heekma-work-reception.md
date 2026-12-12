# Réception indépendante du gel Al-Heekma 2.1.0

Point de départ Work 70ab56e84bcbe848bcfe161d03959ad9503067c6, campagne 4. Propositions examinées au commit 77f41f47d5a713454241547a9a405745c731f8e6. Les changements ont été appliqués fichier par fichier à la branche Work. La branche Tilawa est hors périmètre.

| Écarts | Décision Work et preuve attendue |
| --- | --- |
| V01, V02, V09 | Accès au correcteur commun, réouverture du bilan à zéro, chemins legacy écartés pendant la correction, couverture multipage possible en lecture visible. Démontrer les trois accès et la permanence du compteur sur les états modifiés. |
| V03, V04, V05, V07, V08 | Index non modal, rail selon largeur mesurée, repli sans mise à l’échelle, garde des callbacks, repères prudents, fonds indépendants. Le rail ne se réouvre pas en plein écran lorsque le folio suivant manque de place. Les étendues et le texte phonétique ne sont pas inventés. Le test suit le chemin compact ou rail selon la mesure. |
| V06, V17 | Projection phonétique préparatoire relue. Programmer des mesures par catégorie exige des exemples annotés indépendants, absents du corpus fourni. Le corpus Hussary de la campagne 4 couvre une récitation de référence, un saut et le silence. Il ne comporte aucune erreur phonétique annotée. Toutes les catégories restent désactivées. Le moteur officiel n’a pas été modifié. |
| V10, V16 | Décision d’acquittement distincte de RETAINED et nom du moteur persisté par événement. Les anciens rapports restent lisibles avec leur identité d’origine. Le test vérifie l’absence de crédit et d’assistance. |
| V11, V12, V13 | Récupération d’erreur de MediaPlayer et suppression du gris audio périmé. Le pack et le lecteur existants restent communs. Aucun point intra-verset n’est utilisé sans preuve Waqf/Ibtidāʾ de la piste exacte. Appliquer le repli au verset complet. |
| V14, V15, V18 | Préserver le moteur Hifz, les ressources, les dimensions natives du QCF et les pictogrammes. Tester les parcours instrumentables, enregistrer les réserves sur modèles physiques, libellés WO proposés et parcours non exercés. |

Les mesures acoustiques de réception comparent le flux en cours et le total après fin de prise. Elles n’étalonnent ni la latence humaine ni la prononciation. Les nouvelles alertes de mémorisation restent à l’échelle de la séance. Aucun changement à la progression pédagogique.
