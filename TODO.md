# Explique-moi — à faire

- [x] **Icône** — la nouvelle icône (iconNEW.png) a été essayée en v0.18 puis abandonnée à la demande de
      l'utilisateur (30/09/2026) : v0.19 revient à l'ancienne (violette, livre + ampoule en illustration).
      `iconNEW.png` reste à la racine, inutilisée.
- [x] **Mieux distinguer les expressions des mots** — v0.18 : « se » reste avec son verbe dans les mots
      proposés (`ExplainUseCase.motsDe`, testé). Les locutions fixes ne sont pas traitées.
- [~] **Mieux retrouver la définition de certains mots** (ex. « repenti ») — v0.18 : le mot est aussi
      cherché sous ses formes de base (« repentir », « séparer »…), toujours et seulement sur jw.org
      (`FormesDuMot`, testé sur les vraies pages de wol.jw.org). À vérifier sur le téléphone avec
      « repenti », « repentis », « se repentir ». Limite : les verbes irréguliers (« vu » → « voir »)
      ne sont pas devinés.
- [~] **Réviser mes mots** (module d'ExplainMe) — v0.19-v0.20 (v0.20 : thème clair forcé, boutons du quiz à coins modérés) : bouton sur l'accueil, quiz à 3 choix, boîtes de
      Leitner (1 j / 3 j / 7 j), série et record, écran de fin. Base de données passée en version 2
      (migration qui garde les mots déjà appris). À vérifier sur le téléphone : l'installation par-dessus
      la 0.17 / 0.18 (la migration n'est pas couverte par les tests automatiques).
- [~] **Texte du jour** — v0.24 : bouton « Texte du jour » sur l'accueil → texte de wol.jw.org dans l'appli
      (`JwOrgSource.texteDuJour`, JSON de /wol/dt/, testé sur la vraie réponse du 05/10/2026), chaque mot se
      touche pour son explication ; les mots difficiles (choisis par le modèle, `GeminiExplainer.motsDifficiles`)
      sont en couleur et leur explication est préparée en arrière-plan (`PreparationTexteDuJour`, 2 à la fois) ;
      « Écouter le texte » (`Lecteur`, TTS sorti de la feuille d'explication). Mots préparés = `vu = 0`
      (ni « Mes derniers mots » ni quiz tant qu'ils ne sont pas ouverts) ; Room v3 + `MIGRATION_2_3`.
      Plus rapide aussi pour les mots touchés ailleurs : formes cherchées en parallèle, jeton jw-cdn gardé,
      un seul client HTTP pour Gemini. NON COMPILÉ ni testé au 05/10/2026 (build refusé dans la session) :
      lancer `.\build.ps1 test` puis `.\build.ps1`, installer par-dessus la 0.23 (migration v2→v3).
