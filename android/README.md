# Velocímetro para Android

App nativo (Kotlin + Jetpack Compose), equivalente ao app iOS da pasta `ios/`.

- Velocímetro em arco, rua atual e placa de limite (OpenStreetMap; quando a via não tem limite cadastrado, estimativa pelo CTB com a placa tracejada).
- **Iniciar** e **Parar viagem** têm uma contagem de 3 segundos; tocar de novo cancela. Sair do app ou bloquear a tela durante a contagem para iniciar começa a viagem na hora.
- GPS em serviço de primeiro plano: continua com a tela desligada. A notificação fixa mostra velocidade, limite, rua e o botão **Parar viagem**; no Android 16.1+ ela vira *Live Update* (chip com a velocidade na barra de status).
- Telemetria opcional (Ajustes → Telemetria): força G, altitude GPS/barômetro, pressão, temperatura da bateria/ambiente e painel para nerds.
- Histórico de viagens (início, fim, endereços, tempo, distância e máxima), protegido por biometria ou PIN. Fica no armazenamento privado do app e só entra no backup da conta Google quando ele é criptografado de ponta a ponta.
- Android Auto: tela com velocidade, limite, rua, duas informações e botão de iniciar/parar (sem contagem).
- As duas informações do Android Auto e da notificação são escolhidas em Ajustes → Android Auto e notificação: tempo, distância, força G, altitude, temperatura ou nada.

## Compilar

Requisitos: Android Studio (ou só o SDK com `platforms;android-36` e `build-tools;36.0.0`).

Abra a pasta `android/` no Android Studio e rode, ou pelo terminal:

```bash
export JAVA_HOME="/Applications/Android Studio.app/Contents/jbr/Contents/Home"
./gradlew assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Testes (montam a tela do Android Auto com a validação da biblioteca, sem precisar de carro): `./gradlew testDebugUnitTest`.

## Testar no emulador

O GPS do emulador manda velocidade 0 com `geo fix` simples; passe a velocidade em nós no 5º argumento:

```bash
adb emu geo fix -46.6545 -23.5625 800 9 33.5   # lon lat altitude satélites nós (33,5 nós ≈ 62 km/h)
```

Em Mac Intel use uma imagem sem Google Play (`system-images;android-36;default;x86_64`) e dê 4 GB de RAM ao emulador.

## Android Auto

O Google só publica na Play Store apps de Android Auto de certas categorias; para uso pessoal, instale o APK de debug e, no app Android Auto, ative as opções de desenvolvedor (toque 10× na versão) → **Fontes desconhecidas**. Para testar sem carro, use o Desktop Head Unit (`extras;google;auto`).
