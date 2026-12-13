# Quran Haafidh 2.1.0 · Réception V10

**Candidat signé avec le certificat historique — NO GO officiel.** Exécution du 13 décembre 2026.

## APK signé à réceptionner

- `Quran-Haafidh-2.1.0-code65-CANDIDAT.apk` · 316 878 302 octets · SHA-256 `a4acfdda6332b8019f453ea4854ff2a23793996085f3d69196ccde6dcb42af25`.
- Version 2.1.0 code 65, paquet `com.quransafeguard.hifz`. Signature v2 vérifiée avec Android apksigner, signataire unique `66adc4f0dcf70d716a8050fd4b0195266307576aa2f9bd54c9cbf2851a330e14`. ZIP intègre, `zipalign -P 16` vérifié, contenu identique à l’assemblage privé avant signature. Aucune autorisation réseau, aucun second moteur ni MP3 embarqué. [Transaction de signature et attestation](https://github.com/applicreation0-web/quran-hafidh/actions/runs/49109570190)
- Ressources privées vérifiées sur l’assemblage signé. Neuf fichiers et l’overlay Atlas récupérés par empreinte du code 64, quatre fragments Al-Jalalayn à l’identique, contrôles SQLite 6 236 versets dans chaque traduction et le Tafsir. Atlas 366 unités et 1 053 titres de passages. 604 folios QCF, géométrie et Waqf identiques au code 64. Modèle historique Hikma `31755836528da336a6192121cd7bc82cb41752dddb65566fd000b89c8686da6b`.
- Remise persistante ChatGPT refusée par le quota. Le dossier personnel Google Drive a été contrôlé comme privé, mais le connecteur refuse l’APK de 316 878 302 octets à sa limite de 100 Mio. L’archive Hussary excède la limite de 512 Mio du transfert. Une sauvegarde de reprise a été conservée dans l’espace privé du propriétaire. Les empreintes des quatre blocs et celle du fichier reconstitué ont été vérifiées.

## Reprise et empreintes

- Base V9 `35c186934e6b3b9a7028184f27c95ad3399d4620`, descendante du checkpoint V7 `ec8a10ef`. Source application V10 `4759e1d2f196bfe24aa72c63e1ca836165d92337`. `f3a47777ee9503115561fd61d719b29a2ca80bb8` actualise uniquement les assertions Android de l’index visible et du libellé zéro. [Branche V10](https://github.com/applicreation0-web/quran-hafidh/tree/work/haafidh-210-v9)
- APK isolé V10, 389 087 021 octets, SHA-256 `a590539a1de571e3f0536dfe1c72cd15ddae822f842d6a9659970009e2ba93fd`, paquet `com.quransafeguard.hifz.alheekmaparity`, code 65, certificat de test `646f3e15026ce8cdd5feff77fa3d31b342aac0b25fa418aa688f2b3b3ac59cf6`. Artefact chiffré 16673807458 vérifié, déchiffré et comparé. Son package est distinct de l’installation officielle. [Campagne V10](https://github.com/applicreation0-web/quran-hafidh/actions/runs/49108491875)
- Code 64 de référence vérifié directement avec Android apksigner, SHA-256 `649e1962e95e80311a906fc8247aea0fafe2060102238539532b5273c6e865be`, paquet `com.quransafeguard.hifz`, certificat historique `66adc4f0dcf70d716a8050fd4b0195266307576aa2f9bd54c9cbf2851a330e14`. Recomposition du bloc v2 vérifiée sur ce binaire par les outils Android, avec données à signer identiques aux données historiques. Un contrôle actualisé des capacités du signataire a réussi. [Précontrôle du signataire](https://github.com/applicreation0-web/quran-hafidh/actions/runs/44133292660)
- Entrée d’assemblage officielle non signée, source application identique au commit V10 testé, workflow seul modifié au commit `d1c917d2022f5b88c50127ab9dc562432262d0e7`. Artefact chiffré 16674551155. [Assemblage](https://github.com/applicreation0-web/quran-hafidh/actions/runs/49108740636)
- Hussary intégral, 2 754 296 232 octets. SHA-256 archive `26a22403b462e1e1cd2ba79e9d33369e8b480e2c267b15638b27d71b11f3659c`, manifeste `c8b4ed7f99ce670dc20e2cd79768628b4d9667a512e808cc636422797e800da2`. 6 236 MP3 originaux et trois métadonnées. 200 pistes atypiques isolées par décodage strict FFmpeg, preuve d’identification et non de réception de la lecture Android.

## Revue A · Exigences

| V10 | État et preuve |
| --- | --- |
| §0–1, §14, §19.01, §20.1 | HEAD, ascendance, APK historique et signer contrôlés. Échec V9.2 circonscrit au HTTP 429 Maven avant assemblage, compilation V10 ensuite engagée. |
| §2–3, §19.02, §20.2 | 24 tests JVM ciblés réussis et 1 100 tests de la campagne JVM réussis, avec 1 ignoré et 0 échec, dont l’omission prouvée et les opérations/symboles natifs, absence de correspondance et diagnostics non localisés. Fixtures, aucune certification acoustique de tous les sous-types. Idghām, Iqlāb, Iẓhār restent dépourvus de catégorie dédiée dans ce détecteur. |
| §4, §15, §19.03 | Maquette officielle de composition consultée. En-tête dynamique en deux lignes, bouton d’index séparé, deux colonnes Attendu/Détecté, quatre commandes historiques, portée audio entière affichée. Densité 10/18/54 et 30 sur cinq pages non démontrée sur les trois profils physiques. |
| §5, §19.04 | Archive intégrale et 200 pistes atypiques retrouvées. Corpus séparé de l’APK. Import Android complet et continuité des 200 pistes non démontrés. |
| §16–18, §19.05, §20.4 | Quran-Align exact `Husary_Muallim_128kbps.json`, 6 236 clés uniques, archive SHA-256 `5eeb045d8a7895208c94d2d7ec243567f8f550728835411527c4ffa1e789c9b7`. La source ne lie pas chaque horodatage au SHA-256 de l’enregistrement. Aucune paire intra-ayah de reprise/arrêt vérifiée indépendamment pour activation. Fenêtre ±5 non reçue. Repli annoncé au verset entier. |
| §6, §19.06 | 23/23 empreintes contrôlées, 21 silhouettes Lucide indépendamment épinglées, deux dessins historiques Lecture/Tafsir vérifiés par empreinte et provenance. Aucun vecteur redessiné. E-Ink et vérification physique ouverts. |
| §7, §19.08 | Neuf ressources du manifeste et titres Atlas localisés vérifiés par empreinte sur le code 64 officiel. Intégration contrôlée sur le binaire V10 signé, lecture réelle des contenus à recevoir. |
| §8, §19.07 | Ressources nouvellement ajoutées FR/EN/WO. Relecture humaine du wolof et réception de tous les écrans non réalisées. |
| §9, §19.09–10, §20.3 | Acquis de progression, joker et règles Hifz repris sans changement de ces sources. Le périmètre APK de test exclut la migration réelle et la réception des contenus privés. |
| §10–12, §19.11–13, §20.5 | Double revue menée à hauteur des preuves présentes. Remise persistante du test refusée pour quota. Archive audio au-delà de la limite de 512 Mio par fichier. Signature sur APK réel vérifiée. Migration et réception physique distinctes. |

## Revue B · Parcours utilisateur

- Mise à jour depuis le code 64 et conservation du pack, du calendrier, des annotations et de la progression. Vérifier la mise à jour en place et un démarrage en mode avion sur le binaire privé signé. L’APK de test a un package distinct.
- Hifz et révision active. Vérifier une session multipage, une veille/reprise explicite, Stop, puis la différence entre zéro signalement et absence de correspondance. Contrôler le retour au bon contexte et une seule validation Hifz.
- Correction. Sur une page avec deux signalements au même mot, ouvrir l’index via le pictogramme, écouter Hussary, choisir suivante sans acquitter, cocher un seul signalement et vérifier que l’autre subsiste après veille et changement de langue. La relecture est facultative.
- Étude. En mode avion, ouvrir une traduction Chiadmi et Lóo Ngaabu, Al-Jalalayn et un commentaire Atlas, puis vérifier le retour au même folio et le masque. Refaire l’étape lecture avec une piste hors des pages 1–22 sur un BOOX et un smartphone.
- Installation. Garder la version existante et ses données pour une mise à jour du paquet officiel signé. Conserver le pack Hussary installé. En installation neuve seulement, sélectionner l’archive locale complète via les réglages audio. La réception BOOX physique reste obligatoire.

## Résultats de clôture et conditions de réception

- La campagne JVM compte 1 100 succès, 1 test ignoré et 0 échec. L’APK isolé a couvert 21 exécutions Android sur 17 méthodes. Vingt sont passées dans la campagne groupée. Le dernier scénario, dont la fixture cliquait encore l’ancien titre, a passé après correction de la fixture dans la [relance ciblée](https://github.com/applicreation0-web/quran-hafidh/actions/runs/49111169325). La relance a confirmé le bouton d’index, le maintien du masque, l’écoute, l’acquittement et le bilan zéro. Ces essais instrumentés portent sur la variante isolée.
- Le candidat signé a été contrôlé après assemblage. La migration sur le banc local n’a pas pu commencer. L’installation du code 64 s’est interrompue avec `Failure calling service package: Broken pipe (32)`. Deux tentatives sans streaming ont transféré la référence et expiré en attendant PackageManager. L’installation en mise à jour et la préservation réelle des données restent à recevoir, de même que la réception BOOX physique.
- Les 6 236 pistes originales de l’archive ont été contrôlées contre le manifeste. Import intégral et continuité Android des 200 pistes atypiques restent à vérifier. L’écoute de correction joue le verset entier. Aucune paire intra-ayah n’a réuni les preuves d’alignement de l’enregistrement et de reprise/arrêt requises pour activer ±5 mots.
