# Audit contradictoire avant intégration privée et signature
Référence de départ : 853d09fcdc34255c8dd5e7067edd4f4406d33ffc. Décision NO-GO jusqu'à réception de la nouvelle campagne. Aucune intégration privée, aucune signature pendant cette réception.

## Vérifications indépendantes acquises
- Artefact 16224600332 (campagne 48171545202) : 1048 tests JVM, 307 contrats source, zéro erreur/échec/ignoré, 50 PNG examinés. Preuves sur build public avec consultations synthétiques, pas sur le candidat privé. Les captures attestent plusieurs dimensions, FR/EN/WO, pages masquées/visibles et Fragilités, pas l'ensemble des nouveautés.
- Artefact 16223998804 (48175052737, après correction de confidentialité) : 5 tests Android réussis, traces acoustiques lues. Substitutions ciblées ت/ي 5/5, 0/5 témoins; voyelles 3/6, 1/6 témoins. Multipage 17–18, sept segments, 32107 ms témoin/17552 ms altéré (émulateur, pas BOOX). Annulation worker et checkpoint PCM testés. Aucune généralisation à tout le Tajwid.
- APK release 853d09f, SHA-256 ce603f260aa8abf680746006b8f03326482e260cdb2c0af1085a9b61427b8d07. 304483678 octets; 604 SVG.br, CRC intègre, aucune entrée dupliquée. aapt indépendant : code 65, 2.1.0, package officiel, RECORD_AUDIO et permission interne seulement. Pas INTERNET, ACCESS_NETWORK_STATE ou QUERY_ALL_PACKAGES. Worker :phonetic non public.
- Comparaison du socle 57cc9df à 853d09f : 49 fichiers modifiés, 38 commits. Garde-fou de staging exige hifz-core, voice-runtime, OfflineTilawa, VoiceTrackerProjection, VoiceObservationWindow et MushafView inchangés; vérifier également les hôtes à chaque nouvelle révision.

## Défauts / limites constatés
- PhoneticReviewActivity étendait Activity au lieu de HaafidhActivity; elle n'héritait donc pas du choix FR/EN/WO spécifique à l'application. Correction dans cette transaction. Vérification visuelle sur les trois langues requise.
- Déclenchement Zipformer uniquement sur demande depuis historique d'une prise complète clôturée, pas automatiquement à chaque frontière de page. Ne pas présenter ce comportement comme une correction automatique par page. Pas de coupure audio approximative ou modification du moteur officiel.
- Reprise après arrêt complet : repère enregistré après pause/drainage, reprise à un verset de la route autorisée; ni état interne Tilawa sérialisé, ni restauration de tous les mots déjà dévoilés. En cas d'arrêt sans checkpoint préalable, audio partiel seulement. Test de processus Android réel à compléter.
- Lecture : la route actuelle sélectionne les versets complets de la page et la navigation arrête la prise. La récitation continue multipage en Lecture n'est pas démontrée.
- Audio : lecteur partagé et pause en mémoire, pas de preuve de restauration durable du verset et de la position MediaPlayer après destruction du processus. Pack personnel Hussary 6236 versets non vérifié ici.
- Les captures anciennes utilisent un défilement horizontal pour les commandes sur écran étroit; vérifier accessibilité de chaque commande et absence de recouvrement sur le build à deux moteurs. Ne pas confondre écran émulateur et appareil e-ink physique.
- Masque/Amorces nécessitant ressources privées : impossibilité de prouver leur aspect complet sur l'APK public sans ces ressources. Contrôles de structure et masques synthétiques avant intégration; réception finale privée ensuite, avant signature.
- Aucune validation physique BOOX, aucune mesure complète de charge de récitation réelle de 20 pages. Aucune qualification des voyelles, Madd, Ghunnah, Qalqalah. Garder les catégories non qualifiées désactivées.
 
## Nouvelle campagne
Rejouer le test adversarial historique sur le même APK debug intégrant réellement les deux moteurs (Joker, frontières 1/604, 9 profils/locale, restauration JSON, absence de progression fictive, barre active à 7 commandes, captures). Capturer aussi les nouveaux écrans et états du lecteur et de la correction phonétique via les tests instrumentés dédiés. Examiner les PNG, les retours de tests et les traces, pas seulement la couleur du job. Produire une décision explicite GO/NO-GO avant tout usage des ressources privées ou du certificat historique.
