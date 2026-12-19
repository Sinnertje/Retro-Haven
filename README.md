# Retro Haven

Eigen Android-app voor RomM (https://games.ourhaven.nl).

- Koppelen met een code van 8 cijfers (RomM > Instellingen > Client API Tokens > Pair).
- Systemen (met logo en kleur), games met hoesjes, favorieten, laatst gespeeld en zoeken in alle systemen.
- Bibliotheek: systemen, games, hoesjes, zoeken.
- Spel start schermvullend in de app zelf en draait mee met de telefoon (automatisch draaien) (EmulatorJS-speler van RomM in een webvenster).

Bouwen: op GitHub tabblad Actions > Build Android > Run workflow. De APK staat daarna bij Releases.
De ondertekeningssleutel in `app/retro-haven.keystore` is bewust openbaar, zodat nieuwe builds over de oude heen te installeren zijn.
