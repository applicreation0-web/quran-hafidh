# Quran Haafidh 2.0.0

## Références et preuves

- Développement sur `work/haafidh-200-universal`. Référence historique immuable `fe271ca6c3dff7b9e31ca5b0a2801c9fece3be0c`. Cible `2.0.0`, code 63, package de release `com.quransafeguard.hifz`.
- [Échec SDK de 05500b5d](https://github.com/applicreation0-web/quran-hafidh/actions/runs/46067817238). Correction du chemin `sdkmanager` dans `adebb522`.
- [Campagne Android de e256c8a1](https://github.com/applicreation0-web/quran-hafidh/actions/runs/46121622624). SDK et KVM opérationnels, JVM et contrats exécutés, deux tests Android réussis sur API 35 à 320 dp. Le test des préférences effectue 120 changements et compare les cinq ensembles V3. Le test Fragilités vérifie les pixels des états visible, masqué, dévoilé et repris, le report et l’absence de crédit. L’artefact de cette campagne ne contient pas les PNG car le chemin de collecte différait du chemin utilisé dans le test. La campagne suivante exige ces fichiers.
- [Campagne de 5b4468f](https://github.com/applicreation0-web/quran-hafidh/actions/runs/46122440176). Les trois tests Android ont réussi, dont la recréation dans les six directions après dévoilement. La campagne a échoué à la collecte, après désinstallation des APK de test par le runner Gradle. Le script suivant installe explicitement les deux APK de test sur émulateur, vérifie le code et le nombre de tests, puis récupère les fichiers avant toute désinstallation. Les 24 points de trace du rejeu JVM M8 à 180, 365 et 548 jours concordent octet pour octet avec ceux de fe271ca6.
- Les répertoires Git du Mushaf et de la géométrie partagée ont les mêmes IDs d’arbre sur la référence et le candidat, respectivement `eb8a2594e06dec43f7c7cd68b7de5e3831afe8a8` et `cb500e4ed3e0363894ac56a3c02857d87bd28315`. La comparaison porte sur tous les octets de ces répertoires.
- Le processus d’audit distinct a exécuté des reproductions JVM sur le moteur, avec géométrie QCF et données synthétiques. Les défauts confirmés et les correctifs sont décrits ci-dessous.

## Cartographie et exigences

[Inventaire des activités, stores, tâches et interactions](inventaire.md). Le manifeste et la navigation réelle distinguent notamment l’Atlas moderne de l’activité historique et l’import par le sélecteur système d’une synchronisation autonome.

Les états concernent la portée décrite dans chaque ligne. Le mandat reste applicable aux sous-cas encore ouverts.

| ID du mandat | État | Fichiers et preuve | Travail restant |
|---|---|---|---|
| 0, 1, 2 | Testé en développement | `build.gradle.kts`, workflow 2.0, références ci-dessus | Qualification de la version installée et du certificat officiel |
| 3 | Testé sur les preuves disponibles | Tests historiques, `M8TargetedLongitudinalRegressionTest`, arbres Mushaf et `reader109` identiques. Inventaires historiques dans `docs/audit` et `docs/work-checkpoints` | Compléter la cartographie de toutes les opérations temporaires et des états Android hors export |
| 4 | Testé sur synthétique | `HifzBackup`, `HaafidhV3BackupCompatibility`, `UniversalLearningRouteTest`. Export/import cinq stores, reprises à cinq points d’interruption, intégrité des entrées typées, import universel malformé refusé | Rejouer sur le backup privé de référence et produire le comparatif privé. Tester une mise à jour sur appareil sans désinstallation |
| 5 | Implémenté partiellement | `MainActivity` utilise des destinations, états et ressources stables. `HifzPrefs` et `UniversalLearningRoute` pilotent le parcours. Pictogrammes natifs et état du calendrier pilotés par des identifiants. La vérification compare 95 boutons convertis avec leurs anciens pictogrammes et descriptions | Terminer la séparation des projections formatées et des WebViews. Préserver les identités et les anciens reçus |
| 6 | Testé partiellement | `UniversalLearningRouteTest`, vraies répétitions Sabqi traversant deux plages disjointes dans l’ordre saisi, bornes QCF, poursuite sans crédit de l’espace entre plages | Saisie de plages en pages, versets, lignes, hizb et juz testée. Volume de 1 à 5 lignes configurable pour l’apprentissage, le premier bloc ouvert garde ses lignes et ses répétitions. Les jours Sabqi se choisissent du lundi au samedi, avec prise d’effet le lundi suivant. Sabqi propose aussi 10 à 45 répétitions par pas de cinq pour les prochaines leçons. Les répétitions et calendriers des autres disciplines restent ouverts |
| 7 | Testé partiellement | `JuzMaintenanceStore` et `HifzPrefs`. Juz déclaré admissible dans le maintien indépendant, état suspendu et repris, révision cumulative masquée attendue après achèvement du juz, consolidation admise sur une plage déclarée | Étendre la preuve aux calendriers réels et brouillons simultanés, notamment minuit et langues, et aux passes dont une partie a déjà été travaillée |
| 8 | Testé partiellement | Tests de calendrier, actifs, finales, audio et boule de neige. Les 40 + 5 minutes du profil historique restent inchangées. Les profils universels choisissent un budget de 30, 40, 45, 60 ou 70 min pour les prochaines révisions. Une séance ouverte conserve son budget | Comparaison événement par événement de toutes les disciplines et aides Android |
| 9 | Implémenté partiellement | `MainActivity.showUniversalSetup`, `configureNewProfile`, six étapes et cinq modèles volontaires, récapitulatif avant enregistrement et restauration par l’entrée existante | Exécuter la nouvelle preuve Android de continuité de l’assistant. Sélecteur par sourates et versets intégré et compilé. Étendre le rythme fin par discipline |
| 10, 10.1, 10.2, 10.3 | En cours | [Glossaire](terminologie.md), attestations séparées des compositions et protocole d’entretien | Compléter les attestations orales, le dossier IFAN et l’évaluation avec des locuteurs qualifiés |
| 11 | Implémenté partiellement | `HaafidhActivity`, `values`, `values-en`, `values-wo` couvrent les nouveaux parcours, paramètres, assistant, commandes de sauvegarde et Fragilités. Test 120 changements passé sur `e256c8a1` | Achever chaque écran, dialogues et contenus dynamiques, pluriels, WebView et réinitialisation locale. Vérifier le comportement avec la synchronisation |
| 12.1, 12.2 | En cours | Palette `Ui` crème et monochrome. Chiffres tabulaires demandés au chrono Fragilités | Qualifier typographie, contraste et grands caractères sur toutes surfaces, modes applicables et appareils |
| 12.3, 12.4 | Testé partiellement | `HifzSessionActivity` donne une commande au masquage et une à l’affichage, pictos stables, rangées de 4 et 3 sous 370 dp. Test de visibilité et masque en CI | Tester les sept zones 48 dp réelles, les états désactivés, les descriptions et info-bulles trilingues sur les autres barres |
| 12.5 | Testé partiellement | 604 pages, assets et coordonnées QCF identiques. Rendu et masquage exercés sur l’émulateur d’e256c8a1 | Mesures avant/après à dimensions identiques avec folio centré, barre d’état et zones rendues |
| 12.6, 12.7, 12.8 | Implémenté partiellement | Navigation Parcours et familles de paramètres localisées. États d’accès pilotés par des types et non par les libellés | Revoir accueil, calendrier complet, rythmes et réglages avec grandes polices et pour les trois langues |
| 12.9 | Implémenté partiellement | `CapHifzPanel` affiche les catégories d’acquis réels dans les nouveaux profils | Qualifier graphiques, motifs et unités sur les vues restantes |
| 12.10 | Implémenté | Emblème unique de livre ouvert et lutrin dans l’accueil et l’icône adaptative noire et crème. L’icône adaptative dispose d’une zone protégée par sa marge interne | Vérifier le rendu sur plusieurs masques et tailles de lanceur |
| 12.11 | Bloqué pour essai physique | Préservations QCF, règles d’affichage et commandes physiques testables dans Android | Ghosting, modes de rafraîchissement et commandes physiques sur BOOX |
| 12.12, 13 | Testé partiellement | Historique Android 1.17.24 et test Android 2.0 sur écran étroit. Collecte des PNG corrigée après e256c8a1 | Écrans standard, tablette, paysage pris en charge, échelle de police, captures FR/EN/WO et comparatif chiffré complet |
| 14 | Testé partiellement | 120 cycles des six transitions et sauvegardes stables sur e256c8a1. Test de recréation après une aide exécuté sur 5b4468f. Ajout d’un choix de langue dans Fragilités et test du vrai bouton | Exécuter le test du vrai bouton et étendre la couverture aux chronos, à l’audio, aux répétitions et aux interruptions système |
| 15 | Testé partiellement | Rejeu JVM M8 ciblé à 180/365/548 jours avec traces comparables | Compléter le rejeu Android et les comparaisons de tous les états après chaque événement |
| 16 | Testé partiellement | Déclarations disjointes, aucune progression au démarrage, quatre états de bascule de maintien et consolidation | Tester tous les profils et toutes les modifications des paramètres en conditions réelles |
| 17 | Testé partiellement | Moteur V3 avec journal de restauration, injection de cinq interruptions, vérification de type et de route. CI avec données synthétiques et garde des assets privés | Scénarios Android système, espace insuffisant, conflits Drive. Inventorier contenus réellement empaquetés et droits avant redistribution |
| 18 | Testé partiellement | Audit distinct des règles universelles, exécution de cas synthétiques qui provoquaient des défauts, mutation isolée vérifiant que le tri implicite des plages déclenche deux échecs | Étendre la contre-expertise à l’ensemble des axes et rejouer les autres mutations sur le candidat final |
| 19, 19.1 | En cours | Commits distincts et qualification liée à chaque SHA, présente matrice | Enregistrer le dernier SHA qualifié par porte après chaque campagne |
| 20 | Bloqué | [Continuité historique de signature](../RELEASE_SIGNING_CONTINUITY.md) | Vérifier certificat, mise à jour Android signée et empreinte finale après les autres portes |
| 21 | En cours | Cette matrice, glossaire, code, campagnes et rapports historiques | Assembler les 17 livrables en fin de qualification, avec migration privée et preuves Android |
| 22 | NO-GO | En particulier wolof humain, BOOX physique, restauration privée sur 2.0.0, mise à jour, droits et couverture technique | Aucune release avant franchissement de toutes les portes |

## Défauts reproduits par l’audit distinct

1. Une plage déclarée ne pouvait pas être choisie aussi pour la consolidation. Le moteur autorise les deux déclarations et la preuve d’une acquisition reste distincte.
2. L’éditeur des paramètres acceptait un chevauchement avec le futur parcours d’apprentissage. Il applique désormais la validation déjà imposée par l’assistant.
3. L’import V3 acceptait une chaîne de plages invalide puis le lecteur ne pouvait plus construire le parcours. La restauration vérifie désormais la liste, les types et le curseur universel avant toute écriture.
4. Le maintien universel validait un juz sans proposer la passe cumulative masquée. Le protocole durable et la passe hebdomadaire sont reliés sans action sur le verrou An-Nās.
5. À la recréation de l’activité, le jour ou le réglage pouvait changer le régime Itqān d’une séance ouverte. Le régime et la date de l’activité sont restaurés pour les profils universels. Reste à exercer réellement la bascule jour/régime sur Android.
6. Le choix de langue existe en Paramètres, dans l’assistant et dans le lecteur autonome de Fragilités et dans la révision active chronométrée. Le bouton attend que la sélection de verset ou la piste audio soit fermée. Un test recrée la révision active en pause dans les six directions et vérifie son temps, son corpus et son absence de reçu.

7. Un profil « Révision seule » créait des retards Itqān fictifs. Les compteurs s’appuient désormais sur la date d’activation des disciplines. Les réglages modifiés conservent les affectations antérieures.
8. Un maintien terminé après minuit créait un reçu sur le jour de clôture, même le dimanche. Le reçu universel est daté du créneau où le brouillon a été ouvert. Une fois le protocole terminé, l’écran confirme la validation sans ouvrir un autre maintien.
9. Une restauration pouvait accepter un emploi du temps incompatible avec les disciplines restaurées. Les capacités du calendrier effectif et futur sont vérifiées avant écriture. Les semaines passées restent consultables.

10. Une consolidation profonde ultérieure pouvait rendre impossible la reprise d’un maintien suspendu. Le scénario a été reproduit avec les répétitions réelles du moteur, puis rejoué en JVM après correction. Le reçu du maintien garde sa date d’ouverture, le dernier reçu Itqān partagé reste le plus récent, et le juz reste à revoir tant que la passe masquée attend. La passe clôt uniquement les preuves gelées à son ouverture.

## Test historique avec source externe

Le test du passeport documentaire Ibn Kathir exige un fichier `IK_J2_REVIEW_PATH` issu du Hafs épinglé. La récupération à la reprise a échoué à la vérification SHA-256 de la source externe. Le test documentaire demeure conditionnel et distinct d’un test synthétique qui exécute le validateur de staging avec toutes les mutations originales, dont activation, approbation, pages, droits et troncature. Ces tests de staging n’accordent aucun droit sur un corpus ou une amorce.

## Confidentialité et provenance

Le diff des commits publics 2.0 comparé à fe271ca6 ne contient ni sauvegarde JSON, ni annotation exportée, ni APK, ni clé. La chaîne Android de qualification conserve seulement des résultats et des captures produites avec les données du test. Le build de l’émulateur utilise un suffixe d’application de développement et une signature de test. Les archives de CI excluent les APK et la configuration de signature. Les préférences locales de langue résident dans `haafidh_display`. Elles sont vérifiées séparément des cinq ensembles métier.

| Groupe de ressources | Contrôle à ce stade | Condition à lever |
|---|---|---|
| Mushaf, géométrie et positions QCF | Inventaire des 604 pages, empreintes d’arbres et contrôle de 77 432 mots. `app/src/main/assets/mushaf/SOURCE.txt` épingle le fournisseur et une révision | Vérifier les conditions chez le titulaire des droits et les relier précisément à ces vecteurs et aux données de géométrie |
| Tanzil Uthmani | Fichier source de tests dans `scripts/data`. Les conditions du titulaire exigent texte intact et attribution lors de sa diffusion | Vérifier les notices et le parcours exact de tout dérivé effectivement empaqueté. [Tanzil](https://tanzil.net/docs/text_license) |
| Polices d’interface | Notices SIL OFL incluses pour Patrick Hand et Kalam. Le fichier Patrick Hand contient bien à, ë, é, ŋ, ñ, ó et leurs capitales | Vérifier l’emplacement des notices dans l’archive candidate |
| Pictogrammes | Les ressources vectorielles existantes ont des métadonnées et contrats Lucide. Les nouveaux dessins du lecteur et de l’icône sont dans le code | Recouper le manifeste de toutes les icônes et leurs notices empaquetées |
| Tafsirs, cartes sémantiques, similitudes et amorces | Les assemblages Gradle et les contrôles de séparation public/privé sont identifiés | Vérifier chaque source, ses droits et son attribution dans l’assemblage exact. Le test de non-activation Ibn Kathir ne vaut pas une autorisation de distribution |
| Audio | Les tests peuvent créer un signal PCM synthétique pour exercer le lecteur. Les sources privées restent exclues de l’émulateur public | Vérifier l’installation et les droits de chaque pack déclaré éligible au livrable privé |

## Comparatif Android exécuté

[Campagne 46123203616, commit 66ab606](https://github.com/applicreation0-web/quran-hafidh/actions/runs/46123203616). Les compteurs de l’instrumentation et les captures figurent dans [l’artefact de preuves](https://github.com/applicreation0-web/quran-hafidh/actions/runs/46123203616/artifacts/15255250577). Sept tests Android ont réussi. Quatre à 320 dp couvrent l’assistant, les 120 transitions, le vrai bouton de langue dans le lecteur après une aide et les commandes de Fragilités. Trois autres tests vérifient les pixels visibles, masqués et dévoilés sur les formats ci-dessous. La barre d’état, les cibles de 48 dp et les contours d’indisponibilité sont visibles dans la capture wolof du lecteur étroit. Le récapitulatif de l’assistant a été contrôlé en anglais.

Le rectangle du folio est mesuré sur la capture réelle de l’état visible, par l’étendue de la couleur du fond de folio. Les deux versions sont mesurées à résolution, densité et échelle de police identiques. L’écart des dimensions est nul dans les trois comparaisons.

| Capture portrait Android | Police | Folio 1.17.24 | Folio 2.0.0 | Largeur / hauteur / surface de l’écran |
|---|---:|---:|---:|---:|
| 1 080 × 2 400 px | 100 % | 883 × 1 407 px | 883 × 1 407 px | 81,76 % / 58,63 % / 47,93 % |
| 900 × 1 200 px | 150 % | 565 × 901 px | 565 × 901 px | 62,78 % / 75,08 % / 47,14 % |
| 1 404 × 1 872 px | 150 % | 950 × 1 514 px | 950 × 1 514 px | 67,66 % / 80,88 % / 54,72 % |

Les mesures des deux écrans 4:3 proviennent d’un émulateur Android. Les essais de rafraîchissement, de ghosting et de commandes matérielles restent réservés au BOOX physique.

## Mise à jour Android instrumentée

Le scénario synthétique vérifie une installation de la référence `fe271ca6`, un arrêt de processus avec journal d’import ouvert, le remplacement en place de la version 62 par la version 63, la stabilité de la date d’installation, le retour du journal à l’état cohérent, et la persistance des acquis et brouillons du scénario. Il utilise la signature de développement sur l’émulateur. La vérification sur l’installation personnelle avec le certificat historique reste une porte distincte.

La [campagne 46123712611](https://github.com/applicreation0-web/quran-hafidh/actions/runs/46123712611) du commit `47d8619` a réussi la JVM mais a échoué sur un contrôle de pixels du masque à 320 dp. La génération signalée prête par le lecteur n’explique pas à elle seule la densité d’encre mesurée par Android. La campagne précédente avait réussi sur ces dimensions. Le seuil est conservé et les échecs doivent maintenant conserver les PNG disponibles et l’état de l’activité pour distinguer une fuite de texte d’une capture Android incorrecte.

La seconde revue contradictoire a reproduit un import qui acceptait des corpus ou un brouillon de maintien malformés, et une reprise de passe masquée impossible après le changement de semaine. Les contrôles ont été étendus aux corpus et au juz admissible avant tout remplacement de stockage. La passe masquée universelle conserve les unités attestées lors de son ouverture jusqu’à la validation. Le test d’installation renforcé exige la récupération de production au démarrage et vérifie les cinq réglages du stockage de mémorisation ponctuelle.

La [campagne 46147235523](https://github.com/applicreation0-web/quran-hafidh/actions/runs/46147235523) a conservé les PNG du contrôle d’encre à 320 dp. La capture visible et la capture masquée montrent toutes deux l’alerte système « Pixel Launcher isn't responding » devant le folio. La préparation suivante désactive uniquement ce lanceur sur l’émulateur jetable. Les seuils et les alertes du processus testé sont conservés. [Captures de l’échec](https://github.com/applicreation0-web/quran-hafidh/actions/runs/46147235523/artifacts/15264142972).

La [campagne 46123995402](https://github.com/applicreation0-web/quran-hafidh/actions/runs/46123995402), sur `ba2c48bc`, a réussi neuf exécutions Android, dont le remplacement synthétique 62 → 63 sur la même installation. [Preuves de la campagne](https://github.com/applicreation0-web/quran-hafidh/actions/runs/46123995402/artifacts/15255343125). Le scénario renforcé de la [campagne 46146465409](https://github.com/applicreation0-web/quran-hafidh/actions/runs/46146465409) sur `a4437363` a également réussi les neuf exécutions Android. Il vérifie la récupération au démarrage sans la déclencher dans le test et vérifie le stockage de mémorisation ponctuelle. [Preuves](https://github.com/applicreation0-web/quran-hafidh/actions/runs/46146465409/artifacts/15264386351).

Sur `22c0db6732ffd7197fcae596f72e8564fc58e110`, la [campagne 46149381935](https://github.com/applicreation0-web/quran-hafidh/actions/runs/46149381935) est verte. Onze tests Android ont été exécutés, dont la mise à jour synthétique en place, la révision chronométrée et Fragilités sur quatre formats. [Preuves](https://github.com/applicreation0-web/quran-hafidh/actions/runs/46149381935/artifacts/15265515677).

Sur `2b484b4fb3cc5160a143cf9337421f7550d0c994`, la [campagne 46182430968](https://github.com/applicreation0-web/quran-hafidh/actions/runs/46182430968) a réussi la suite Android, les tests locaux et la mise à jour synthétique. Ce commit inclut les répétitions Sabqi paramétrables et l’édition des passages déclarés avec protection du travail ouvert.

Sur `87a0b9c814cdfea6d90d345de3a266e7a4ef4a8d`, la [campagne 46182859281](https://github.com/applicreation0-web/quran-hafidh/actions/runs/46182859281) a réussi douze exécutions Android. Le test vérifie les sept jours sur le rail et le passage d’année. Le cycle des 120 changements vérifie aussi les douze mois et un 29 février. Les premières captures montraient la tête du Parcours en haut de page. Elles ont mis en évidence des titres restés en français. Le scénario suivant sépare les captures du Parcours et du calendrier rendu dans le champ visible. [Résultats et captures de la campagne](https://github.com/applicreation0-web/quran-hafidh/actions/runs/46182859281/artifacts/15278522625).

## Contrôles supplémentaires de la reprise du 28 novembre

- Apprentissage. L’estimation universelle compte les séances sur les blocs physiques réellement ouvrables. Quatre extraits d’une ligne séparés donnent quatre séances, même avec un plafond de cinq lignes. Le premier bloc ouvert conserve sa longueur, son jeton et son protocole si le réglage change.
- Répétitions et déclarations. Les nouvelles leçons Sabqi universelles peuvent utiliser un nombre choisi, avec masquage progressif et reprise 5+5 après dévoilement final. La leçon ouverte garde son protocole et son jeton. Les dossiers de maintien ou de révision ouverte empêchent de retirer leurs passages déclarés. Les réglages n’accordent aucune ligne acquise.
- Sabqi et langue. Sur les profils universels, un dévoilement est inscrit dans la preuve du bloc avant l’affichage. Le prochain appui « Répétition » le compte exactement une fois, même après recréation. Le test JVM vérifie la prolongation du protocole après un dévoilement en phase masquée. Le scénario Android des six transitions est ajouté et compilé.
- Langues et chronométrage. Le test Android vérifie désormais la locale de l’activité recréée et le titre de la révision, en plus de la conservation du brouillon. Il ajoute un changement pendant le chronométrage et vérifie l’intervalle de temps écoulé, le masque et l’absence de reçu.
- Compatibilité Android. La base d’API du SDK confirme que `List.of`, `List.copyOf` et `Map.of` arrivent après le niveau minimum déclaré. `String.isBlank` arrive encore plus tard. Les chemins d’assistant, de projection Cap Hifdh et de restauration ont été corrigés pour éviter ces appels directement. La qualification d’exécution sur niveaux d’API anciens reste ouverte.
- Assemblage des ressources de développement. `:hifz-app:mergeDebugAssets` a réussi. L’inventaire contient 604 folios, un fichier d’origine, la géométrie et les waqf, quatre fragments de géométrie des mots, les ressources de lecteur, les notices de polices, les index d’amorces et de cartes, le fichier d’origine audio sans enregistrements, ainsi que quatre fragments SQLite du Jalalayn anglais historique. Aucune clé, sauvegarde ou ressource Atlas privée n’a été relevée dans cet assemblage. Les quatre fragments Jalalayn restent soumis à la vérification des droits de la traduction. [Notice quran-svg](https://github.com/quran-ws/quran-svg/blob/main/NOTICE.md) · [Notice quran-svg-elements](https://github.com/quran-ws/quran-svg-elements/blob/main/NOTICE.md) · [Édition informatique du Complexe](https://qurancomplex.gov.sa/mushaf-computer-publishing)
- Certificat de référence. L’empreinte SHA-256 du certificat public historique archivé a été relue et concorde avec le mandat. La vérification de signature de la 2.0.0 reste liée au futur assemblage privé qualifié.

## Reprise du 29 novembre

Les [campagnes 46183866642](https://github.com/applicreation0-web/quran-hafidh/actions/runs/46183866642) et [46184586971](https://github.com/applicreation0-web/quran-hafidh/actions/runs/46184586971) ont chacune réussi 13 exécutions Android. La preuve Sabqi comprend six transitions FR, EN et WO après un dévoilement et avant le décompte de la répétition. La dernière campagne vérifie le rail du calendrier dans le champ visible et les titres localisés du Parcours.

La [consultation Tafsir et Traductions](consultation.md) réutilise la commande de Lecture et les hôtes bas et latéral. L’audit a confirmé trois défauts de l’ancien code, à savoir le panneau encore accessible sous le masque libre, la perte du verset de consultation Atlas lors d’une recréation et les réponses asynchrones périmées. Le panneau commun corrige ces trois chemins. Les nouvelles épreuves utilisent du texte synthétique et attestent l’état des cinq stores Hifz avant et après.

L’Itqān approfondi universel inscrit le dévoilement dans la preuve physique avant d’afficher le texte. Le contrôle JVM fait recréer le wrapper du stockage à la 29e répétition, consomme l’aide une seule fois et vérifie la prolongation à 40 sans attribuer d’acquis. Les protocoles historiques restent vérifiés par leur suite de non-régression. L’émulateur API 26 est ajouté comme preuve distincte, à côté de l’exécution API 35.

Le catalogue public [EveryAyah](https://everyayah.com/data/Husary_Muallim_128kbps/) permet de vérifier l’identification du dossier audio Husary Muallim 128 kb/s. Une autorisation applicable aux fichiers exacts n’a pas été trouvée dans cet index. Les preuves publiques utilisent un signal synthétique.

La comparaison M8R événementielle a rejoué la même instrumentation JVM dans le code historique `fe271ca6` et dans la branche de développement. Les 1 093 empreintes journalières sont identiques, avec 180, 365 et 548 observations par horizon. Le contrôle couvre J0, J1, J7, J30 et J90 ainsi que le passage post-An-Nās, les dates reportées, la réouverture du stockage, l’expiration de l’affichage, les reçus et les identifiants physiques appris, stabilisés et acquis. La même empreinte inclut le curseur Itqān et l’historique visible. Ces scénarios M8R comparent les événements exercés par le moteur dans cette suite JVM. Les séances et configurations qui suivent d’autres chemins disposent de preuves séparées.

L’audit du 29 novembre a également entraîné trois contrôles d’import. Un manifeste dont l’auteur ou l’identifiant d’édition diffère du registre est rejeté. Une empreinte est vérifiée lors de la réouverture d’un pack. Le choix du fichier et la saisie de son empreinte sont conservés pendant une rotation du lecteur. Les contrôles d’audit ajoutés au scénario Android couvrent des données exclusivement synthétiques.

La [campagne 46242542517](https://github.com/applicreation0-web/quran-hafidh/actions/runs/46242542517) a exécuté le premier scénario de consultation. Le contrôle des cinq stores a révélé que l’activation du masque libre en Lecture créait la valeur de dispersion du masque dans le store Hifz. La valeur est désormais enregistrée dans les préférences propres à Lecture. Une éventuelle valeur historique y est reprise en lecture seule. L’assertion compare toujours les cinq stores complets. Les données de progression ne sont pas exclues de la comparaison.

Le premier job du niveau API 26 dans la [campagne 46243441670](https://github.com/applicreation0-web/quran-hafidh/actions/runs/46243441670) a échoué avant la suite applicative, car l’image AOSP utilisée n’exposait aucun fournisseur WebView. Le job utilise désormais l’image Google APIs du même niveau et contrôle le fournisseur avant de lancer les essais. Cette correction du banc ne vaut pas résultat de qualification.

Les contrôles JVM, les contrats source et le lint Android ont réussi après mise à jour du traitement du geste Retour. Les écrans concernés utilisent le dispatcher AndroidX. Le lecteur de séance conserve son traitement de la touche physique. Le contrôle de provenance CI impose l’absence du répertoire de corpus Tafsir dans les APK éphémères et ajoute une capture du panneau à partir d’un texte de test synthétique.

Les profils universels peuvent sélectionner les juz complets à maintenir dans Paramètres → Corpus. Le réglage historique reste le parcours sur tous les juz admissibles. Un juz partiel ne peut pas être sélectionné. Les validations de configuration et d’import protègent le juz déjà ouvert, quelle que soit la sélection suivante.

Le job Android 35 de la [campagne 46244111322](https://github.com/applicreation0-web/quran-hafidh/actions/runs/46244111322) a réussi 21 exécutions, avec mise à jour de test 62 → 63, vérification des cinq stores après la consultation et l’activation du masque libre, et changement de langue après dévoilement en Sabqi et Itqān. Les quatre captures du panneau contiennent uniquement la fixture de traduction synthétique. La relecture a relevé un onglet tronqué à 150 % et la première ligne du texte hors du cadre sur téléphone étroit. La suite suivante vérifie le libellé sans points de suspension et la ligne du texte visible, après regroupement des commandes et déplacement de l’import d’un pack déjà présent dans les détails. [Captures et résultats Android 35](https://github.com/applicreation0-web/quran-hafidh/actions/runs/46244111322/artifacts/15303552488).

### CI 46245171583 — scénario maintien suspendu

Le job API 26 a réussi ; le job API 35 a échoué sur 1 des 14 tests de la suite principale, avant la reprise du maintien. Le test fournissait 1:1 comme curseur suivant alors que le corpus de travail fusionne le juz déclaré et la plage approfondie : le calcul canonique de `EligibleCorpus.nextAnchored` donne 1:2. La preuve V7 fige ce curseur et refuse une clôture incohérente. Le scénario Android conserve la tentative invalide comme contre-épreuve, compare les préférences avant/après, puis utilise le calcul du lecteur et conserve les assertions de reçus. Une régression JVM cible le même contrat. Aucune garde du moteur n'est modifiée. Résultats du nouveau candidat à vérifier en CI ; aucune qualification finale revendiquée.


### CI 46251637097 — contrats linguistiques historiques

Le job minimum Android API 26 (141310945290) a compilé et exécuté six tests avec succès, y compris les mutations SQLite sur les imports. Le job API 35 (141310945579) s'est arrêté avant l'instrumentation sur deux échecs parmi 306 contrats source : `ClaudeNoGoRegressionSourceContractTest.groupedCycleRepetitionActionOnlyAppearsOnTheUnitsLastPage` (510) et `FinalUiPolishSourceContractTest.legacyCoreActionsStillExist` (147). Les assertions attendaient encore les chaînes françaises littérales. La correction conserve le lien exact entre l'action de répétition et le contrôle de dernière page, les icônes des actions historiques, et exige les trois ressources non vides en FR/EN/WO. Aucun changement moteur, aucune assertion supprimée sans remplacement. Le nouveau candidat doit rejouer toute la campagne avant qualification.


### Reprise du 29 novembre — Mémorisation libre, comparaison et audio

CI 46252142841 entièrement verte. CI 46254167976 : API26 réussie (7 tests, dont nouvel essai Mémorisation libre), job API35 arrêté avant instrumentation sur un seul ancien contrat source sur 306 (`ClaudeNoGoRegressionSourceContractTest.freeMemActivityAlsoOffersTheDirectSurahPicker`, ligne 534). Le nouveau contrat conserve l'icône, le callback exact et le saut de page, mais utilise la ressource trilingue. Les écrans Similitudes et Correspondances adoptent HaafidhActivity ; les commandes, titres et états audio et comparaison sont localisés. Les contenus éditoriaux et les libellés historiques utilisés comme identifiants restent intacts ; les projections de classifications, notices et frises restent à étudier et localiser. Les nouveaux termes WO restent provisoires. Rejouer l'intégralité des contrats et les preuves Android ; aucune qualification visuelle ou linguistique complète déduite de ce commit.


### Reprise du 29 novembre — progression, PDF et refus critiques

CI 46255333827 sur f124c7ed intégralement verte (API26 et API35). Le candidat suivant localise la carte Progression, le lecteur PDF Maududi, plusieurs messages de refus de crédit et de reprise, et le dialogue de réinitialisation. Les conditions de crédit, le calcul des jauges, les motifs graphiques, les callbacks et les clés persistantes ne changent pas. L'assertion d'erreur de Progression vérifie désormais le même Toast avec la ressource localisée. Les libellés WO sont des propositions de travail, non une validation humaine. Les notices de contenu, le Cap Hifdh (CapHifzPanel), les réglages restants et la couverture visuelle restent ouverts. Rejouer intégralement la CI.


### Retour visuel utilisateur — calendrier FR/EN/WO

Les captures de la campagne 46255333827 montraient des titres, horaires et états vides français sur EN/WO. Les chaînes de l'en-tête, les horaires, les titres des séances, les prévisions compactes et les états vides sont désormais projetés dans la langue d'activité. Les méthodes historiques de formatage demeurent intactes pour les contrats ; les décisions, dates et reçus ne reçoivent jamais les valeurs localisées. Les détails complexes et anciens libellés de reçus non reconnus ne sont pas prétendus intégralement traduits. L'épreuve instrumentée existante exige désormais les trois états vides, le titre, les horaires et les commandes matin/soir effectivement rendus. Rejouer la CI et inspecter les nouvelles captures avant qualification.


### Reprise calendrier et Cap Hifdh

CI 46259785974 sur 46dc94f entièrement réussie. CI 46260312758 sur be3cd1e : API26 réussie ; JVM 936 tests, une assertion obsolète de libellé français échouée et un test ignoré. Le contrat de navigation du calendrier pointe maintenant vers son identifiant de ressource. Les contrats BOOX de détails et du Cap Hifdh vérifient les mêmes chemins, flèches, échéances et accès aux acquis via ressources localisées. Le panneau Cap Hifdh utilise les chaînes trilingues pour ses commandes, jalons, historique et messages courants, sans mutation des calculs ni des stores. Les textes du Canvas CapHifzTimelineView, certains résumés et annonces d'accessibilité restent à localiser. Rejouer la CI cumulative avant tout gel.


### Qualification cumulative — contrats de calendrier

CI 46259785974 (46dc94f) réussie sur API26 et API35. CI 46262033131 (8af4ed5) : API26 réussie, API35 arrêtée sur 2 contrats source obsolètes sur 306, Haafidh11715VisualSourceContractTest ligne 49 et PhoneProgrammeSourceContractTest ligne 19. Les contrôles conservent le filtrage des lignes vides à partir des données non traduites, les appels de rendu localisé et leur délégation au formateur historique. Aucune règle métier ou condition de crédit modifiée. Rejouer tous les tests, particulièrement l'instrumentation des trois calendriers ; ne pas présumer la réussite.


### Audit visuel — 29 novembre

Les 30 captures de la CI 46259785974 ont été récupérées (artefact 15310345685). Rapports XML : 306 contrats source, zéro échec ; 936 tests unitaires, zéro échec, un ignoré. Les captures téléphone confirment une occupation excessive des six pictogrammes et un bilan FR dans les vues EN et WO. Correctif : plafond téléphone 80dp, marges réduites et titre 16sp, pas de changement BOOX ni du dessin d'origine, aucun déplacement des actions. Bilan localisé sur les mêmes compteurs calculés, historique non traduit conservé ; test des trois langues et du plafond de taille ajouté au scénario instrumenté. CI 46268114167 avait franchi JVM/contrats au moment de cette écriture, instrumentation encore en cours. Nouvelle campagne à vérifier avant de qualifier le candidat. Les traductions WO restent à relire humainement.


### Reprise du 29 novembre — audit des preuves 46268654049 et frise

Artefact 15313132975 relu : 936 tests unitaires recensés (0 échec, 1 ignoré), 306 contrats source (0 échec), 30 captures. Le test ignoré est `IbnKathirAmorceBridgeTest.productionCiReviewCanNeverBeRuntimeCueData`, conditionné par IK_J2_REVIEW_PATH absent. Les mutations synthétiques ne remplacent pas ce contrôle documentaire. Les six captures téléphone calendrier/parcours montrent les titres et états vides localisés, le bilan et la compaction des pictogrammes. Ngoon à 20 h reste à arbitrer. Ce candidat déplace les textes affichés et annonces de CapHifzTimelineView dans 32 ressources FR/EN/WO, avec arguments indexés identiques, sans modification du calcul des positions, des jalons, de la géométrie, des callbacks ou des stores. Deux assertions source contrôlent les mêmes chemins de rendu via leurs identifiants. Les libellés wolof restent des propositions non validées. Compilation, CI, inspection de la frise réelle et audit du panneau restent obligatoires. Aucun GO release.


### Reprise — validation CI et libellés résiduels Cap Hifdh

La campagne 46274458930, sur 5863fd6193da2df5970d5023e33059526b56da0a, a réussi après rejeu du job API26 (tentative 2). Le premier échec était la résolution du plugin Kotlin Compose 2.3.21, avant compilation. Le job API35 et les contrats étaient déjà verts. Le candidat suivant localise dix ressources du panneau Cap Hifdh (30 entrées FR/EN/WO), y compris les annonces de jalons, l’état réel du jour, les reprises et la synthèse hebdomadaire non affichée. Les mêmes données physiques et appels de lecture sont conservés ; aucun changement de moteur ou de crédits. Validation WO et inspection instrumentée restent nécessaires.


### Reprise — dialogues du parcours et créneau du soir

Ce candidat localise les dialogues Fragilités (file, pages, erreur), le refus d’une séance hors créneau et les annonces d’accessibilité Accueil. Les gardes de date et de discipline, la sélection de la page, les appels de navigation et les stores restent inchangés. Les dix références wolof au créneau du soir passent de Ngoon à Guddi, choix provisoire cohérent avec l’horaire habituel de 20 h et le panneau Cap Hifdh ; la compréhension de ce terme pour des horaires personnalisés reste à confirmer par relecture humaine. L’épreuve instrumentée du calendrier impose Soir/Evening/Guddi et vérifie la présence des nouveaux textes. Aucun GO linguistique ou release déduit de ces modifications.


### Reprise — rubriques principales des paramètres

CI 46279864493 intégralement verte sur b82fa254. Le candidat localise 40 libellés et explications des réglages (120 entrées FR/EN/WO) : plages, acquis, rotation, audio, E-Ink, lexique et schéma pédagogique. Les contrats d’affichage suivent les identifiants de ressources sans supprimer les contrôles de lecture seule ni les appels historiques. Aucun changement des stores, du calcul de cadence ou des protocoles. Les résumés dynamiques, certains dialogues et diagnostics restent à contrôler ; la relecture wolof demeure obligatoire.


### Reprise — états dynamiques des paramètres

CI 46282739145 arrêtée sur deux contrôles Gradle de convergence qui exigeaient des chaînes françaises désormais externalisées. Le commit 5072597c contrôle les mêmes callbacks et ressources FR/EN/WO, sans retrait des gardes. Sa CI 46290365984 est en cours. Ce candidat localise 14 états et messages dynamiques (42 entrées) : acquis, lignes restantes, positions de travail, corpus, compte de sourates et état d’import audio. Les compteurs, positions, validation du pack, droits de lecture SAF et appels de navigation restent identiques. Le cycle instrumenté de 120 changements de langue vérifie également le formatage des lignes restantes et la conservation des références canoniques. Le wolof reste provisoire ; les dialogues historiques, les textes d’erreur internes et le diagnostic nécessitent encore un audit. Pas de GO release.


### Reprise — trois contrats de source après localisation

CI 46290599222 : API26 verte ; API35 arrêtée sur 3/306 contrats de source (BackNavigation, Lot2, PhoneProgramme). Les trois attendus cherchaient des littéraux FR désormais remplacés par ressources. Vérification du code : bouton Retour, callback goBack, ajout des plages de stabilisation et absence de contrôle d’édition des acquis restent identiques ; la note FR est conservée exactement. Le candidat corrige les assertions pour couvrir les vrais callbacks et ressources, sans retirer les contrôles de non-crédit et de non-édition. Aucune modification du code de production. Nouvelle CI exigée avant GO.

### Reprise Work du 29 novembre

- Le socle `8952a746` a deux jobs verts en [campagne 46294086453](https://github.com/applicreation0-web/quran-hafidh/actions/runs/46294086453). Le ZIP contient 936 tests JVM recensés (935 exécutés, 1 ignoré), 306 contrats source réussis et 30 captures Android. L’examen des quatre formats confirme la présence de la barre système et des commandes de Fragilités. La consultation des captures utilise un corpus synthétique.
- Le diagnostic, les vitesses affichées, les résumés et dialogues de cadence historiques et les libellés de plages sont passés dans les ressources FR/EN/WO. Le contrôle de la position réelle et de l’accès à la résolution de quarantaine est conservé. Les notes historiques sur An-Nās sont réservées au parcours historique. Le premier job API35 s’est arrêté sur un contrat exigeant un libellé français littéral. Les contrats ont été réorientés vers les mêmes données et callbacks et vers la ressource française correspondante. L’exécution locale de 302 assertions JVM de présentation a réussi.
- Le fichier Hafs exact du contrôle historique J2 a été retrouvé dans le commit amont `427d198e42465fc813c59acdc224271ac87e0695`. Son SHA-256 correspond au verrou d’origine. La génération locale du dossier documentaire a réussi avec 1 903 groupes, 604 pages comportant un départ, et zéro approbation. La CI 2.0 construit ce dossier dans l’espace temporaire du runner pour exercer le test auparavant ignoré. Le pont de staging ne reçoit aucune activation d’amorce.
- L’export local V3 et la restauration utilisent maintenant le même verrou durant toute la lecture des cinq stores. Un test Android vérifie cette condition à chaque accès. Le contrôle des manifestes et du code a retrouvé l’export/import Android par SAF. La synchronisation automatique Drive, la réconciliation à deux appareils et la gestion des conflits restent à qualifier.
- Le contrôle de confidentialité a repéré des attentes issues d’une ancienne sauvegarde dans un script de rejeu et des valeurs personnelles dans un checkpoint historique. Le script lit désormais les attentes depuis un fichier local passé en troisième argument. Le checkpoint ne contient plus le détail de cette progression dans l’arbre courant. Ces informations existaient dans l’historique Git. Aucune réécriture d’historique n’a été effectuée.
- Les 604 folios, la géométrie du lecteur, les ressources des mots QCF et les fragments historiques Al-Jalalayn sont identiques à `fe271ca6`. Les contrôles de couverture Chiadmi et Lóo Ngaabu se trouvent dans [Consultation](consultation.md).
- Le certificat historique a été vérifié en [campagne 44133292660](https://github.com/applicreation0-web/quran-hafidh/actions/runs/44133292660). L’installation signée 62 → 63, `today.json` de référence, le BOOX physique et la revue humaine du wolof restent des portes ouvertes. Décision de ce jalon **NO-GO**.


### Sécurité des fichiers de sauvegarde SAF — reprise avant audit Work

Le restore refuse une version de fichier coercible (chaîne ou nombre fractionnaire), sans modifier les cinq stores. L'import refuse les octets UTF-8 malformés et les données après le document JSON. L'export constitue d'abord le snapshot complet, refuse une taille supérieure à la limite d'import et ne signale le succès qu'après fermeture du flux du fournisseur SAF. Les deux tests Android de rejet de sauvegarde sont ajoutés aux campagnes API26 (11 tests) et API35 téléphone (20 tests), avec les nouveaux cas. Ce changement ne crée ni synchronisation automatique Drive, ni fusion entre appareils. L'APK signé, la sauvegarde personnelle exacte et le BOOX physique restent à qualifier. Aucun corpus réel n'est ajouté.
