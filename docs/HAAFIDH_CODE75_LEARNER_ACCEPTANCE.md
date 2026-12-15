# Code75 — critères de réception après essais réels du code74

Ce contrat complémentaire du 15 décembre 2026 prévaut sur toute conclusion de conformité tirée des seuls tests de composants. Les défauts constatés sur le 74 sont des cas de non-régression à traiter, pas une preuve de défaut du moteur Hikma lui-même. Ne pas modifier le 74 depuis ce chantier.

## Architecture et responsabilités
- Un seul moteur vocal cible (TajweedFormer V4 officiel), une seule logique de page et de relecture corrective partagée par Lecture masquée libre et Révision active. Ne pas intégrer une seconde reconnaissance de secours. Les deux écrans restent distincts et les règles de crédit Hifz restent propres au parcours.
- Un seul cycle: lecture libre -> bilan final (ou demande explicite si dernier mot manquant) -> sélection de la première correction -> écoute Husary facultative -> tentative vocale -> validation si preuve réelle ou coche de secours après tentative infructueuse/indisponibilité -> prochaine correction -> déverrouillage -> feuilletage manuel -> reprise du micro. Micro principal arrêté durant le bilan et l'écoute, jamais de validation par le son Husary.
- Les états de la récitation sont liés au takeId et au folio courant; les défauts d'autres récitations restent séparés de la liste de défauts de la prise courante. Une page sans faute n'est déclarée telle que si les contrôles effectivement exécutés le permettent. Correct, autocorrigé, faute confirmée sélectionnée, hors profil, à vérifier: états distincts; non couvert/non évalué ne signifie pas correct. Une incertitude ne rejoint jamais la liste des défauts confirmés.
- Diagnostic fiable avant choix de profil, ensuite présentation: même ensemble de fautes pour le compteur, la frise, les encadrés et les explications. Pas de diagnostic inventé, ni de seuil ajouté. Le dévoilement n'est pas la validation acoustique. Ne pas multiplier les signaux d'une même erreur.
- Cinq familles candidates essentielles: omission de mots, ajout de mots, substitution de mots/passages, consonnes, voyelles courtes. Ajouter uniquement celles dont le signal et la localisation sont qualifiés. Pas d'activation automatique d'un ajout/substitution lexical sur un simple écart de texte ou de phonème. Tajwid (Madd, Ghunnah, Qalqalah, autres) optionnel et seulement si qualifié. Presets et statuts réellement fournis par la calibration du modèle, sans extrapolation; sélection indépendante des familles.
- Reprise spontanée: répétition et accent ne sont pas des fautes en soi. Autocorrection reconnue supprime la faute résiduelle du mot concerné uniquement. Une confusion non résolue ne doit pas sauter de page. Si la reprise rend le contrôle acoustique non applicable, afficher une vérification neutre, jamais une faute fabriquée.

## Réception obligatoire dans CHAQUE mode vocal sur le véritable candidat APK
Scénarios et résultats:
1. Lecture correcte: zéro fausse alerte sur les prises de référence, sans promettre zéro faux positif en général.
2. Omission volontaire: localisation et correction si preuve.
3. Ajout volontaire: signalement lexical si preuve.
4. Substitution de mots ou passage: cas de confusion avec un passage similaire, distinction des erreurs lexicales et des erreurs phonétiques.
5. Consonne: localisation, lettre attendue/prononcée, explication articulatoire adaptée.
6. Voyelle courte: erreur localisée.
7. Reprise de deux ou trois mots: pas de pénalité pour répétition; autocorrection reconnue retire uniquement la faute résiduelle correspondante.
8. Dernier mot non reconnu: bilan accessible sans feuilletage, état neutre.
9. Récitation d'une autre page: pas de saut de page automatique.
10. Folio multi-sourates: pas de bilan prématuré, ordre exact; acquis de 2969417a (campagne 49608549888 réussie), attention à la liaison, Basmala et waqf.
11. Mot non reconnu: vérification neutre, pas d'oubli inventé.
12. Relecture infructueuse: coche de secours accessible, sortie explicite sans blocage définitif.
13. Veille Android: conservation de la progression et reprise maîtrisée.
14. Écoute Husary: aucun crédit de lecture apprenant.
15. Anciennes erreurs: pas de pollution du compteur de la prise courante.
16. Bilan automatique, verrou de feuilletage et reprise du micro: parcours complet dans les deux modes, même grille.
17. Arrêt volontaire et reprise: pas d'oubli sur les mots non récités.

Pour chaque cas acoustique consigner vérité attendue, sortie moteur et couverture, décision du filtre et raison, signal affiché/compteur, résultat de relecture. Mesurer faux positifs, faux négatifs et localisation par famille sur mêmes entrées 74/75, sans inventer des seuils. Tester également sur BOOX physique, puis smartphone/tablette. Qualification JVM et instrumentation seules insuffisantes. FR/EN/WO, identité crème/noir Patrick Hand et pictos gelés, calendrier/Joker/Hifz/sauvegardes sans régression. Aucun APK prétendu prêt tant que les limites et résultats de l'APK exact ne sont pas documentés.

## Statut au moment de ce contrat
Aucune des nouvelles familles lexicales n'est déclarée qualifiée. Le fonctionnement commun des deux modes reste à implémenter et vérifier; le test V4 isolé n'est pas une réception de Haafidh. L'acquis de géométrie du 74 a été importé en tant que source de référence, pas comme validation du parcours complet. Aucun seuil ou modèle acoustique modifié.

## Pictogrammes contractuels validés par l'utilisateur, capture du 15 décembre 2026
Les cinq nouveaux symboles de diagnostic ne modifient pas les 23 pictogrammes historiques. Ressources Android ajoutées dans ce chantier :
- Omission : ic_voice75_omission (Lucide circle-minus).
- Ajout : ic_voice75_addition (Lucide circle-plus).
- Substitution : ic_voice75_substitution (Lucide replace).
- Consonne : ic_voice75_consonant (Lucide audio-lines).
- Voyelle courte : voice75_icon_short_vowel (les trois diacritiques arabes, pas d'emoji).
Les quatre géométries proviennent des SVG Lucide tag 0.456.0. Les rendre en noir sur crème, avec inversion de contraste seulement si nécessaire pour la sélection. Aucun ajout permanent à la barre de navigation. Les utiliser dans le sélecteur des familles, la frise et le bilan des deux modes. Les marques phonétiques précises du détail restent des diacritiques ou lettres natives correctement localisées; ne pas confondre une famille avec une preuve acoustique. Ne jamais afficher un pictogramme de faute si celle-ci n'est pas confirmée. Qualification visuelle obligatoire sur BOOX et smartphone, y compris lisibilité des diacritiques détachés et absence de chevauchement. À ce stade les ressources sont créées; le raccordement des trois surfaces et leur réception ne sont pas encore réalisés.

## Rectification prioritaire de l'utilisateur — 15 décembre 2026
Le mécanisme de fragilités a été supprimé. Ne pas le réintroduire dans le 75, ni les deux rappels automatiques qui y étaient associés. Utiliser uniquement la liste des défauts et leur traitement pédagogique selon les règles actuelles, sans inventer de calendrier de rappels. Le bilan ne concerne que la prise courante; une autocorrection étayée retire le défaut résiduel concerné. Cette rectification prévaut sur les mentions historiques contradictoires, y compris les anciens documents de transfert du 74. L'absence de réactivation doit être vérifiée dans le code et sur le candidat réel; cette mise à jour documentaire ne prouve pas encore la conformité du binaire.

## Concordance visuelle et diagnostic — trois traitements historiques
Conserver les traitements du renderer VoiceQuickReview.java vérifiés sur le code74 hérité : omission confirmée = mot masqué par la couleur du papier; erreur lexicale confirmée = gris uniforme sur l'ancrage exact; erreur phonétique confirmée = mot visible hachuré. Un ajout n'a pas de mot attendu à surligner : n'utiliser qu'un ancrage inter-mots réellement établi, jamais griser un mot voisin innocent. Vérification neutre = mot révélé avec encadré discret, hors compteur et frise des défauts; pas de quatrième catégorie de faute.
Une seule liste finale des défauts confirmés, localisés et sélectionnés de la prise/page courantes doit alimenter compteur, pictogrammes de frise, surlignage, détail et file corrective. Chaque défaut dispose d'un identifiant stable; une ligne de la frise peut agréger plusieurs défauts sans perte de type, d'ancrage ou de nombre. Plusieurs défauts sur un mot ne doivent ni être dupliqués ni effacés par la correction d'un seul; la priorité graphique existante omission > lexical > phonétique n'altère pas les diagnostics sous-jacents. La correction reconnue ou l'acquittement explicite met à jour simultanément la liste restant à traiter, compteur, frise et marque correspondante; une coche n'est pas une preuve acoustique.
Aucune marque de correction pendant le dévoilement. Le niveau de sensibilité ne change que les candidats de fin de prise, jamais les événements de dévoilement. L'écoute Husary est indépendante du diagnostic; elle ne masque pas les hachures ni ne valide la faute. Préserver la couleur du papier, les glyphes QCF et la lisibilité e-ink. Réception : mêmes récitations sur les quatre presets, mêmes positions de dévoilement; concordance identifiant/type/ancrage entre tous les affichages pour chaque défaut retenu, en Lecture masquée et Révision active, y compris défauts multiples sur un mot, ajout non localisable, autocorrection, mot neutre, relecture et acquittement. Les composants graphiques hérités existent; leur raccordement au moteur V4 et leur qualification intégrée restent à réaliser.
