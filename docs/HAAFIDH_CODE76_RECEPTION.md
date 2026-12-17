# Quran Haafidh 2.1.0, code 76 — réception

Point de départ GitHub vérifié : `b0e9d752f0f57c27e6305742e6f9d34b4b9c7072`. Branche dédiée : `fix/haafidh-code76-integration-reception`. La CI de ce jalon utilise la variante interne.

## Décisions applicables du 17 décembre

1. Un saut ou une non-reconnaissance indéterminée dévoile le mot sous un encadrement en pointillés. Il porte le libellé « Omission ou diction à vérifier » et impose une correction. Le compteur des fautes confirmées reste distinct. La distinction acoustique entre les deux causes n’est plus un critère bloquant.
2. Le registre localisé alimente Mushaf, frise des défauts, compteurs, bilan et correction. Les vérifications ambiguës sont matérialisées dans le Mushaf et le bilan. Les résultats provisoires et les suites de passage non récitées restent exclus du zéro validé.
3. En fin de page, Husary permet l’écoute sans acquitter le mot. Le micro réévalue le mot dans son contexte. La coche devient accessible après démarrage effectif d’une relecture non concluante. Le journal distingue l’acceptation du moteur de l’acquittement manuel.
4. Lecture masquée et Révision active utilisent le même ordre de décision du verrou. L’état d’évaluation survit à la fermeture du panneau et à la relance de l’activité. Les deux modes gardent le folio en cours et les corrections locales.
5. Les réglages Facile/Normal gouvernent la tolérance native. Essentiel/Intégral gouverne le périmètre des corrections. Le JSON sauvegarde les deux choix.
6. La qualification et le transfert utilisent le connecteur GitHub et GitHub Actions. L’atelier signe via sa filière privée existante quand les entrées sont accessibles. Aucune connexion au Codespace ou action intermédiaire n’est attendue du propriétaire.

## Premier lot

- Les deux modes conservent le verrou d'une page non évaluée après fermeture de la boîte de dialogue. Une panne en cours de révision active est également conservée.
- Le passage d'une page dont le bilan est traité emprunte le contrôle de navigation de l'activité même lorsque le geste vient du panneau de correction. La reprise automatique vise seulement le folio suivant.
- La fin réellement observée et le résultat natif final déterminent si les vérifications couvrent le folio. Un geste prématuré ne transforme pas toute la fin non récitée en vérifications mot par mot. Le compteur distingue signalements et mots à vérifier et masque le zéro sans évaluation.
- R01 dispose d’un test Android qui injecte la page 5 dans la file de production avec une cadence fixe et mesure la fin du transport. Les versets de référence sont du Husary public vérifié et concaténé. Ce test n’est ni une prise humaine continue ni une mesure du temps de rendu.
- Les sauvegardes chiffrées du code 75 complet et du pack Husary sont visibles dans l’atelier Drive, avec les manifestes. Le déchiffrement n’a pas été effectué dans Work. Les campagnes 49988026865 et 49996530967 ont terminé le job de signature historique. Elles ne couvrent que leurs entrées code 75.

## Raccordement natif et préparation de l'atelier

- Le calculateur conserve les versions et seuils épinglés. Le recalage avant natif est autorisé en récitation. Le retour de 1 à 3 mots passe par une recherche native filtrée sur les versets du folio, puis réévaluation par le scoreur. Les observations hors périmètre restent exclues de la projection.
- Début de suivi annoncé après acquittement du SDK et ouverture du micro. Les erreurs de l'isolate ou de la session remontent au transport pendant la prise. Les traces séparent file, événements et fin SDK.
- Le filtre Essentiel identifie le remplacement de voyelle courte par les phonèmes natifs. La priorité native reste la clé de tri. Les autres diagnostics applicables restent disponibles en Intégral.
- L’arbitrage du mandat de reprise autorise un pointillé neutre et une relecture obligatoire pour les sauts ambigus. Dans l’amont épinglé, `_commitSkipped` crée le même verdict `skipped` avec `normal/delete`, `cleanAsr` vide et des timestamps à zéro même si un mot a été perdu par le suivi. L’application dévoile le mot localisé, l’intitule « Omission ou diction à vérifier » et le compte séparément. La coche de secours demande le démarrage effectif d’une tentative et traite une seule fois les diagnostics du même mot. Une page partiellement évaluée conserve son verrou.
- Ajout des deux préférences vocales autorisées au JSON de sauvegarde et au journal transactionnel de restauration. Les anciens exports restent lisibles.
- La fabrication publique est limitée à l'entrée CMS chiffrée, code 76. L'assemblage privé réutilise le corpus historique vérifié, les outils de l'atelier, le mode léger et la signature détachée existante. Aucune signature du code 75 n'est réutilisée.
- Les attestations privées enregistrent la restauration intégrale du code 75 complet (2 897 132 818 octets) et du pack Husary (6 236 pistes, 2 754 296 625 octets) dans le Codespace. Le coffre GPG et les parties chiffrées existent. La restauration de la clé depuis ce coffre, la sauvegarde indépendante du binaire léger et l'accès Prod en direct restent à constater.

## Campagnes et pièces

- [50017040363](https://github.com/applicreation0-web/quran-hafidh/actions/runs/50017040363), `8976c354` : compilation et JVM terminées. Trois tests Android du tableau de bord ont réussi en interne sur Pixel 6 émulé. Le test ajouté de page 5 a interrompu le job sans mesure exploitable. Les captures n'ont pas été publiées lors de ce run.
- [50018242158](https://github.com/applicreation0-web/quran-hafidh/actions/runs/50018242158), `e3c61639` : AAR Flutter assemblé. La suite JVM a repéré une assertion du contrat de libération du micro après l’insertion d’une trace. Le correctif conserve l’ordre et la séquence de libération historique. Cette campagne n’a produit ni CMS ni preuve Android.
- L’atelier historique présente un écran de connexion distinct. Le flux Actions et connecteur reste utilisable sans intervention propriétaire. Les ressources et fichiers de secours sont conservés dans le stockage existant.
- Le pack historique est distribué par verset. Une fenêtre audio exacte de ±5 mots nécessite des horodatages appariés à cette édition Husary, ainsi que leur validation. L’écoute du verset entier continue d’exister. La fenêtre exacte reste non reçue.

- [50028914510](https://github.com/applicreation0-web/quran-hafidh/actions/runs/50028914510), `cb4daf23` : erreur de compilation dans la chaîne Java du rendu des pointillés et du double soulignement. Les retours à la ligne ont été échappés et le JavaScript résultant a passé le contrôle syntaxique. La variante suivante est le seul essai applicable à ce rendu corrigé.

- [50030028646](https://github.com/applicreation0-web/quran-hafidh/actions/runs/50030028646), `b8185ef6` : compilation Android et exécution de 1 145 tests JVM. Une assertion du garde historique de rendu Hikma a échoué et trois tests ont été ignorés. Le correctif conserve explicitement les deux familles de hachures historiques. Les tests JVM, les preuves Android et le transfert chiffré disposent d’étapes indépendantes après compilation.

- [50031577622](https://github.com/applicreation0-web/quran-hafidh/actions/runs/50031577622), `73897f00` : compilation Android et JVM réussies. L’exercice injecté est resté au folio 4 au geste suivant, et le test folio 5 s’est interrompu avant d’émettre les mesures. Le test de veille de 15 s dans la Lecture masquée fait partie des deux tests du tableau de bord qui ont réussi. L’assembleur a produit [l’entrée chiffrée pour l’atelier](https://github.com/applicreation0-web/quran-hafidh/actions/runs/50031577622/artifacts/17105747189). Le ZIP GitHub totalise 177 489 734 octets. SHA-256 indiqué par GitHub : `e82d9a05d7da7379c01695b3963334f24bb5b1c52abe2fffdc30669101f31c1f`. La reprise Android isole l’état injecté de l’exercice réel laissé en attente par l’essai de veille et remonte les classes d’erreur du banc de folio 5.

- [50034539037](https://github.com/applicreation0-web/quran-hafidh/actions/runs/50034539037), `9b3ed819` : les [trois essais Android du tableau de bord et de veille](https://github.com/applicreation0-web/quran-hafidh/actions/runs/50034539037/artifacts/17107386549) ont réussi après isolation des exercices synthétiques. Le folio 5 a reçu `IllegalArgumentException` avant tout compte de trames. La variante interne est intentionnellement `isDebuggable = false` alors que le banc exigeait `BuildConfig.DEBUG`. Le nouveau garde autorise l’entrée de test exclusivement pour la qualification Carryover. Le transfert privé et les seuils du moteur restent inchangés.

## Atelier de signature historique et Husary

- L’[archive CMS](https://github.com/applicreation0-web/quran-hafidh/actions/runs/50031577622/artifacts/17105747189) a été récupérée par le connecteur GitHub. Campagne de fabrication `50031577622`, commit compilé `73897f00da187eb31c8e4092e9f71ec568a0e2b5`. Le SHA-256 indiqué pour le ZIP d’artefact est `e82d9a05d7da7379c01695b3963334f24bb5b1c52abe2fffdc30669101f31c1f`. Le contrôle `aapt` du squelette a confirmé le paquet historique et la version 2.1.0/code 76. L’enveloppe ne contient ni clé SDK, ni corpus privé, ni audio embarqué.
- Le modèle inactif [haafidh-code76-light-v2.yml.in](../signing-input/haafidh-code76-light-v2.yml.in) reprend le workflow historique et utilise une branche de signature réservée au code 76 léger. L’atelier vérifie le ZIP, déchiffre le CMS avec son destinataire existant, vérifie `COMMIT.txt` et le manifeste `SHA256.txt`, puis utilise `scripts/assemble_code75_private_offline.py --version-code 76 --light` avec le code 64 historique et l’activation Production locale. `scripts/haafidh_code75_detached_v2.py --version-code 76` génère ensuite les métadonnées exactes. Seuls ces octets opaques et le workflow épinglé à leur taille et SHA-256 passent au signataire. Attacher le résultat avec la nouvelle attestation, contrôler v2/certificat/package/version, puis mesurer taille et SHA-256. Aucune intervention sur le Codespace n’est demandée au propriétaire. L’accès Work au binaire privé assemblé et à l’activation Production reste indisponible.
- Les **28 volumes CMS Husary** de `000` à `027` concordent avec les noms du manifeste Drive et sont tous téléchargeables selon le connecteur. Total chiffré observé : 2 754 312 753 octets. L’attestation de restauration historique indique un ZIP de 2 754 296 625 octets, 6 236 pistes et le SHA-256 `b303a118f1a684d503c5b048d46b4222b2a39d29b0f7f4c119c373ed77046132`. Ce jalon a vérifié l’inventaire sans retransférer le pack. Il ne constitue pas un nouveau déchiffrement des volumes.
- Identité au niveau des blobs Git entre la base et la reprise pour `HifzAudioPack.java`, son test `HusaryVoicePlaybackTest.java` et le manifeste d’actifs privés. Le stockage de l’import reste `filesDir/audio/husary-muallim`. L’activation du pack suit la validation du manifeste SHA-256 et permet de restaurer le pack existant après un échec d’activation. Les 29 fichiers modifiés à la reprise n’incluent ni les actifs du Mushaf ni les politiques de programme, Joker ou profils d’appareil. Les contrôles JVM ont réussi sur la révision utilisée pour le CMS. Les essais Android portent sur deux activités réelles et un extrait Husary de test. L’import complet, le scénario d’archive invalide et l’upgrade signé restent hors preuve sur le candidat.
- L’import par verset et l’écoute corrective du verset entier restent utilisables. Le dossier Husary ne livre pas d’index vérifié de minutage par mot pour cette édition. La fenêtre exacte de cinq mots de chaque côté reste non reçue.

- [50036930467](https://github.com/applicreation0-web/quran-hafidh/actions/runs/50036930467), `d4eaafc5` : folio 5, Husary par verset concaténé, 268,173 s, cadence de capture dans la file de production. Passage 2:26 → 2:27 observé en direct. 117 mots visibles sur 125, 8 vérifications, mot terminal absent. Aucun octet de PCM perdu selon les compteurs (8 581 538 octets capturés, envoyés et acquittés). Résultat SDK après fin du flux en 131 ms. La file atteint 224 trames pendant l’attente du moteur, prêt en 18 029 ms. Le nouveau correctif déclenche l’acquisition après cet acquittement. Le contrôle final distingue verdict natif du mot ultime et projection. La cause de l’absence du dernier mot reste ouverte.

- [50099146028](https://github.com/applicreation0-web/quran-hafidh/actions/runs/50099146028), `31660afd` : folio 5 reçu sur émulateur pour le scénario du dernier mot. Le drain a remis le suffixe natif à partir de 262,720 s ; le curseur natif a progressé de 420 à 422. 118 mots observés sur 125, sept neutres, un verdict terminal natif non skip, drain 135 ms. Les statuts neutres ont été contrôlés dans la projection commune aux deux modes. Ce run ciblé ne démontre ni les trois familles sur prises annotées, ni le parcours complet, ni un verdict terminal sans avertissement. Les témoins natifs séparés couvrent aussi une fin continue, le mot final véritablement absent et une référence qui se termine avec la sourate, sans spécialiser l'algorithme pour le folio 5.
- L’ancien parcours continu pouvait suivre une observation du folio suivant. Le code 76 conserve le moteur et sa position native, sans rétablir le changement de page avant traitement des anomalies ni exiger la lecture du folio suivant.

## Statut de réception

| Scénario | Statut | Portée |
| --- | --- | --- |
| R01 | REÇU (scénario folio 5) | Dernier mot observé avec verdict natif non skip ; catégorie exacte et cas complémentaires en qualification. |
| R02 | NON TESTÉ | Reprises 1–3 mots, folio 604 et 2:282 à qualifier. |
| R03 | NON TESTÉ | Aucune preuve native des trois défauts sur des prises humaines annotées. Skips conservés comme vérifications. |
| R04 | NON TESTÉ | Correctif source. Parcours des deux activités, reprises micro et trois pages à recevoir. |
| R05 | NON TESTÉ | Suite du tableau de bord prévue avec rapports injectés et parcours de lecture d’un extrait audio. |
| R06 | NON TESTÉ | Campagne matérielle des deux modes requise. |
| R07 | NON TESTÉ | Pas de binaire signé code 76. Migration, contenu et BOOX restent à recevoir. |

**NO-GO livraison à ce jalon.** Aucun APK privé produit. Contrôler la compilation et les mesures de la page 5, poursuivre les correctifs natifs et préparer le transfert CMS après qualification.
