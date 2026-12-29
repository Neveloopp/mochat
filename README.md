# Mochat
Mensajería para Android (Kotlin, Jetpack Compose, Signal Protocol) con backend en Node 22.13+.

## Backend
    cd server && npm install --omit=dev && SERVER_PORT=3000 DATA_DIR=./data node src/index.js

## APK (JDK 21, SDK 36, NDK 27.0.12077973, Gradle 8.14.3)
    cd android && MOCHAT_SERVER_URL=https://tu-servidor gradle :app:assembleDebug

## Bots
Se crean con @botfather. Librerías: https://github.com/Neveloopp/mochat-bots
Los chats con bots van cifrados con Signal (librería mochat-bots 0.3.0). BotFather es el propio servidor y no cifra.

Estado: 1.27.0-beta. Incluye temas, estados, stickers, bots con Signal, grupos y llamadas 1 a 1 (solo STUN, sin TURN). Muchas funciones sin probar en teléfonos.
