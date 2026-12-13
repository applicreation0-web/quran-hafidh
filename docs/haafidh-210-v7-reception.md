# Quran Haafidh 2.1.0 · réception V7

13 décembre 2026. Statut officiel **NO GO**. Candidat de réception 2.1.0 code 65.

## Référence du binaire

| Vérification | Résultat |
| --- | --- |
| Branche | `work/haafidh-210-heekma-native-parity` |
| Source compilée | `0b652697ad0f1bc2a0538e9b6d753106423c6057` |
| Campagne | [49082552810](https://github.com/applicreation0-web/quran-hafidh/actions/runs/49082552810), réussie |
| Artefact chiffré | 16663331073, ZIP SHA-256 `a89af8acbf842b4f7259b0cfdc500105de3ca44a194b8c1524f3e83c1bc3486d` |
| APK extrait et contrôlé | 389 077 809 octets, SHA-256 `4c914ee72c35a2ebf6676dae275289ae1eb67e575ba2dd4667a995d622a58ec5` |
| Paquet | `com.quransafeguard.hifz.alheekmaparity` |
| Certificat de test | `689bcaab25d93eb2a9e811239e74c7016638db76004fed86fd39f81251cfb300` |
| JVM | [16662829488](https://github.com/applicreation0-web/quran-hafidh/actions/runs/49082552810/artifacts/16662829488), 1 097 réussites, 1 ignoré, 0 échec |
| Android | [16663747215](https://github.com/applicreation0-web/quran-hafidh/actions/runs/49082552810/artifacts/16663747215), 21 exécutions réussies sur 17 méthodes distinctes, dont les essais acoustiques ciblés |
| Contrôle binaire | ZIP et signature valides, aucune permission Internet, 604 folios, géométrie et waqf, 152 pistes de l’aperçu et 37 fichiers natifs/Flutter identiques à `758ce2a` |

Le paquet isolé s’installe en parallèle de `com.quransafeguard.hifz`. L’artefact GitHub chiffré est une référence de traçabilité du binaire. Le commit `7e2bf8c` demande un nouveau certificat destinataire public pour les futures remises chiffrées et concerne uniquement le workflow.

## Corrections et preuves

- Lecture et mémorisation masquée. Cerveau avec état sélectionné, œil pour la visibilité temporaire, casque Hussary dans Lecture, les séances Hifz, la mémorisation libre et les Fragilités. En pause, le casque annonce la reprise. Le minuteur utilise les commandes Haafidh. Le bilan utilise un saut gauche distinct du retour. Aucune réécoute personnelle ajoutée.
- Atlas et Correspondances. Tracés distincts, épaisseur commune de 2,2 unités dans Android et le WebView. Quinze vecteurs renforcés avec géométrie, couleurs, angles et extrémités identiques. L’inventaire statique couvre 112 ressources et 216 références Java. Les anciens contrôles autonomes montrent deux divergences déjà présentes dans `758ce2a`, sur les empreintes historiques des vecteurs cerveau et Tafsir.
- Frise. Gouttière native séparée, repères plus faciles à toucher, index compact, conservation de la mesure de la page à l’ouverture de l’index. En simulation Chromium sur les folios QCF 1, 2, 5, 6, 15 et 604 et quatre tailles, la largeur utile passe de 220 à 242 px à 320 dp et de 293 à 315 px à 393 dp. Le test confirme le ratio et les repères imprimés. Les cas 10, 18 et 54 diagnostics sur une page et l’ensemble du scénario 30 sur cinq pages restent à qualifier.
- Langues. Messages d’import audio FR, EN et WO. Les clés et les paramètres de format correspondent pour les ressources Android. 28 contrôles locaux de source réussis, en plus de la campagne GitHub. La réception exhaustive des textes et des commandes sur les trois écrans physiques reste ouverte.

## Corpus Hussary et conditions de la version officielle

- Les 6 236 MP3 EverAyah Husary Muallim ont été récupérés et vérifiés avec les empreintes originales. Les 152 pistes historiques sont identiques. Taille des MP3 `2 752 910 232` octets. Manifeste SHA-256 `c8b4ed7f99ce670dc20e2cd79768628b4d9667a512e808cc636422797e800da2`.
- Le vérificateur local du projet a refusé l’assemblage au-dessus de `2 147 483 647` octets. 6 036 pistes passent le décodage strict FFmpeg. Les 200 autres produisent de l’audio en mode tolérant avec des erreurs de trame. L’installation et la lecture du corpus intégral restent à qualifier. Le lecteur du bilan utilise le verset entier, selon les limites disponibles pour cet enregistrement.
- L’APK officiel signé 2.0.0 code 64, paquet `com.quransafeguard.hifz`, a été vérifié. Empreinte du binaire `649e1962e95e80311a906fc8247aea0fafe2060102238539532b5273c6e865be`. Certificat historique Haafidh `66adc4f0dcf70d716a8050fd4b0195266307576aa2f9bd54c9cbf2851a330e14`. L’empreinte `6c706f…` correspond à Quran Safeguard.
- Les neuf ressources épinglées par le manifeste 2.1.0 ont été retrouvées à l’identique dans le code 64 signé, avec les titres Atlas localisés. Chiadmi et Lóo Ngaabu couvrent chacune les 6 236 versets avec contrôle d’intégrité SQLite. 18:19 et 33:5 concordent avec la référence wolof. Alyasa figure en 6:86 et 38:48. Al-Jalalayn couvre 6 236 entrées. Le candidat isolé ne contient que les ressources de la réception de test. La migration avec les packs privés, la signature officielle du nouveau binaire et la réception BOOX physique restent ouvertes.
