# Explique-moi

> Le sens d'un mot difficile, en langage simple, à partir des publications de jw.org.

<img src="app/src/main/res/drawable-nodpi/ic_launcher_art.png" width="96" alt="Icône Explique-moi">

Explique-moi est une appli Android pour mieux comprendre les mots difficiles d'un texte. Elle cherche la définition sur wol.jw.org, puis la reformule simplement avec Gemini. Elle propose aussi le **texte du jour**, où chaque mot peut être touché pour obtenir son explication, et un module de **révision** des mots appris.

<img src="store/capture-accueil.jpg" width="300" alt="Écran d'accueil d'Explique-moi">

## Fonctionnalités

- Explication d'un mot, appuyée sur les définitions trouvées sur wol.jw.org.
- Recherche du mot sous ses formes de base, par exemple « repenti » → « repentir ».
- Texte du jour : les mots difficiles sont surlignés et leur explication est préparée à l'avance.
- Révision : quiz à 3 choix avec des boîtes de Leitner (1 j / 3 j / 7 j), une série et un record.

## Comment l'appli a été construite

- **Langage** : Kotlin, vues XML, Room, OkHttp, Jsoup pour lire les pages web.
- **IA** : API Gemini (Google). La clé est saisie par l'utilisateur dans les réglages et stockée chiffrée (`security-crypto`).
- **Développement assisté par IA** : le code a été écrit avec [Claude Code](https://claude.com/claude-code).
- **Ce qui a marché** : appuyer la reformulation sur une vraie définition, ce qui la rend plus fiable que l'IA seule.
- **Limites connues** : les verbes irréguliers (« vu » → « voir ») ne sont pas devinés, et les locutions figées ne sont pas reconnues.

## Lancer le projet

Pas besoin d'Android Studio : la compilation se fait dans Docker.

```powershell
.\build.ps1          # APK de debug dans .\out\
.\build.ps1 test     # tests unitaires
```

Une clé API Gemini est nécessaire. Elle se saisit dans les réglages de l'appli.

## Licence

[MIT](LICENSE)
