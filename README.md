# Trivia Flashcard App

A Java Swing trivia game with flashcards, timed quizzes, Open Trivia Database
categories, and selectable color themes.

## Run on Windows

Install Java 11 or newer, then double-click `Run-Trivia-Game.bat`. The launcher
compiles the app and opens the Swing window.

The app loads local categories from `.txt` files in the application folder or
the `categories` subfolder. Each line should contain a question and answer
separated by `|`, for example:

```text
What is the capital of France?|Paris
```

Live categories require an internet connection to the Open Trivia Database.

## Build with Docker

Start Docker Desktop, then build the Java source in a container:

```powershell
docker build -t trivia-api-flashcard-app:build .
```

This image is a build check; it compiles the app but does not launch the Swing
window. Run the GUI on Windows with `Run-Trivia-Game.bat`.


website link: https://coruscating-pika-ca0066.netlify.app
