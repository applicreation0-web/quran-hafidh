# Quran Haafidh 2.1.0, code 76 — réception

Point de départ GitHub vérifié : `b0e9d752f0f57c27e6305742e6f9d34b4b9c7072`. Branche dédiée : `fix/haafidh-code76-integration-reception`. La CI de ce jalon utilise la variante interne.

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
- L’omission confirmée est un blocage de réception. Dans l’amont épinglé, `_commitSkipped` crée le même verdict `skipped` avec `normal/delete`, `cleanAsr` vide et des timestamps à zéro, même si la position a sauté faute de reconnaissance. Ce signal ne distingue pas ces causes. Il reste neutre.
- Ajout des deux préférences vocales autorisées au JSON de sauvegarde et au journal transactionnel de restauration. Les anciens exports restent lisibles.
- La fabrication publique est limitée à l'entrée CMS chiffrée, code 76. L'assemblage privé réutilise le corpus historique vérifié, les outils de l'atelier, le mode léger et la signature détachée existante. Aucune signature du code 75 n'est réutilisée.
- Les attestations privées enregistrent la restauration intégrale du code 75 complet (2 897 132 818 octets) et du pack Husary (6 236 pistes, 2 754 296 625 octets) dans le Codespace. Le coffre GPG et les parties chiffrées existent. La restauration de la clé depuis ce coffre, la sauvegarde indépendante du binaire léger et l'accès Prod en direct restent à constater.

## Statut de réception

| Scénario | Statut | Portée |
| --- | --- | --- |
| R01 | NON TESTÉ | Test page 5 ajouté. Résultat et horodatages à relever dans la CI. |
| R02 | NON TESTÉ | Reprises 1–3 mots, folio 604 et 2:282 à qualifier. |
| R03 | NON TESTÉ | Aucune preuve native des trois défauts sur des prises humaines annotées. Skips conservés comme vérifications. |
| R04 | NON TESTÉ | Correctif source. Parcours des deux activités, reprises micro et trois pages à recevoir. |
| R05 | NON TESTÉ | Suite du tableau de bord prévue avec rapports injectés et parcours de lecture d’un extrait audio. |
| R06 | NON TESTÉ | Campagne matérielle des deux modes requise. |
| R07 | NON TESTÉ | Pas de binaire signé code 76. Migration, contenu et BOOX restent à recevoir. |

**NO-GO livraison à ce jalon.** Aucun APK privé produit. Contrôler la compilation et les mesures de la page 5, poursuivre les correctifs natifs et préparer le transfert CMS après qualification.
