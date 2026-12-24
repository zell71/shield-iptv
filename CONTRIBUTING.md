# Contributing

Bug reports, ideas and pull requests are welcome.

## Before you open an issue

- Never paste a playlist address, an Xtream server, a username, a password or an API key. Describe the problem with made-up values such as `http://example.invalid`.
- Say which device and Android or Fire OS version you're on.
- This app plays playlists you already have. Requests for channels, playlists or providers will be closed.

## Pull requests

- Keep each pull request to one change, and say what it does in plain words.
- Run the tests first: `./gradlew testDebugUnitTest`. Screen changes come with updated screenshot tests, which render to `app/build/screenshots`.
- Every push runs a secret scan. Use made-up values in tests (`example.invalid`), never real logins or addresses.

## Security problems

Please don't open a public issue for a security problem. Use GitHub's private vulnerability reporting on this repository instead.
