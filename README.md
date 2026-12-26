# Mochat
Mensajería para Android (Kotlin, Jetpack Compose, Signal Protocol) con backend en Node 22.13+.

## Backend
    cd server && npm install --omit=dev && SERVER_PORT=3000 DATA_DIR=./data node src/index.js

## APK (JDK 21, SDK 36, NDK 27.0.12077973, Gradle 8.14.3)
    cd android && MOCHAT_SERVER_URL=https://tu-servidor gradle :app:assembleDebug

## Bots
Se crean con @botfather. Librerías: https://github.com/Neveloopp/mochat-bots
Los chats con bots solo van cifrados si el bot usa el SDK de Node; las claves son fijas y el servidor las reparte. BotFather no cifra.

Estado: versión 1.20.0-beta, con muchas funciones sin probar en teléfonos.
