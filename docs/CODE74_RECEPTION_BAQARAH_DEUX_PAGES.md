# Code 74 — Réception réelle sur deux pages d'Al-Baqarah

Statut : protocole de réception, aucun résultat acoustique nouveau à ce stade. Base des corrections : 40381e754b267df5b6268d1181aa60d7d721753c. Ne publier aucun APK 74. Un build de test interne isolé est nécessaire pour la réception Android.

## Conditions préalables
Compilation Android et tests JVM, vérification du contrat natif, parité Lecture masquée/Révision active, profils 1/2, circuit Husary/relecture/coche, frise et compteur, veille et navigation. Ne pas prétendre à une réception si ces préconditions ne sont pas satisfaites. Ne modifier ni modèle, ni seuils de détection, ni alignement natif. Aucune R&D.

## Corpus et essais
Retenir les pages physiques QCF v2 14 et 15 (choix proposé, proche du passage 2:94). Lire leurs versets exacts depuis la géométrie embarquée. Deux pages complètes, enchaînées dans les deux modes. Utiliser Husary Muallim original vérifié pour le contrôle sans faute, et des récitations humaines effectivement prononcées et annotées pour les trois familles critiques et le tajwid. Une piste audio éditée (omission par montage) est une fixture acoustique contrôlée, pas une récitation humaine fautive. Une injection JSON ne constitue pas un test acoustique. Ne jamais inventer un enregistrement ni conserver de voix utilisateur dans le dépôt. Si audio fautif indisponible : marquer NON TESTÉ.

Sur chaque page : passage correct, omission volontaire, substitution de consonne, changement de voyelle courte, madd/ghunnah au niveau 1 puis au niveau 2, reprise de 2–3 mots, correction vocale, déblocage, transition. Vérifier également l'absence de report de compteur entre pages et les rappels de fragilités sur deux séances distinctes.

## Mesures et preuves
Pour chaque faute annotée : référence sourate/verset/mot ; attendu humain ; résultat natif Hikma exact ; événement reçu ; catégorie sélectionnée ; résultat réel compteur/frise/encadré ; état du verrou ; résultat de relecture et fragilité. Comparer les résultats natifs avec l'application officielle lorsque possible. Distinguer faux négatif natif, perte au raccordement et erreur d'interface. Relever les faux positifs sur le contrôle correct. Dénominateurs explicites par famille, par page et par mode ; jamais de taux de réussite extrapolé à tout le Coran à partir de deux pages.

Consigner le SHA de la source testée, appareil ou émulateur, identité/version du modèle, provenance des audios, commandes et preuves d'exécution, captures et écarts. Aucun résultat de test source, simulé, ancien ou non exécuté ne doit être présenté comme un résultat de récitation réelle. Ne pas déclarer la réception acquise si un test critique échoue ou n'est pas exécuté.
