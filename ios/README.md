# Velocímetro para iPhone (com CarPlay)

App nativo em SwiftUI que mede a velocidade pelo GPS, mostra a rua e o limite da via (OpenStreetMap)
e mantém uma **Live Activity** com velocidade, limite e rua. No iOS 26 essa Live Activity aparece no
painel do **CarPlay**, sem precisar de app próprio de CarPlay.

## Estrutura

| Pasta | O que tem |
|---|---|
| `Velocimetro/` | App: tela com mostrador em arco, GPS, consulta de rua e limite |
| `VelocimetroWidget/` | Extensão com a Live Activity (CarPlay, tela bloqueada, Dynamic Island) |
| `Shared/` | Código usado pelos dois: dados da Live Activity, placa de limite, cores |
| `project.yml` | Receita do projeto para o XcodeGen |

## Como abrir e rodar

1. Instale o **Xcode** pela App Store e abra uma vez para aceitar a licença.
2. Aponte as ferramentas para ele (pede senha):
   ```bash
   sudo xcode-select -s /Applications/Xcode.app
   ```
3. Instale o XcodeGen e gere o projeto:
   ```bash
   brew install xcodegen
   ```
   ```bash
   cd ios && xcodegen
   ```
4. Abra `Velocimetro.xcodeproj`. Em **Signing & Capabilities**, escolha o seu time nos dois alvos
   (`Velocimetro` e `VelocimetroWidget`).
5. Conecte o iPhone e rode (⌘R). Toque em **Iniciar viagem** e permita a localização.

## Testar no CarPlay

- **No carro:** com o iPhone no iOS 26, inicie a viagem e conecte ao CarPlay. A Live Activity aparece
  no painel; se não aparecer, confira em Ajustes › Geral › CarPlay › (seu carro) se widgets e
  atividades ao vivo estão ligados.
- **No Mac:** baixe o *Additional Tools for Xcode* (developer.apple.com/download) e use o CarPlay Simulator
  com o iPhone conectado por cabo.

## Histórico de viagens

- Ao tocar em **Iniciar viagem**, o app grava o local de início assim que o GPS tiver uma leitura boa
  (até ±50 m). Ao tocar em **Parar viagem**, grava o local de chegada, o tempo decorrido, a distância
  e a velocidade máxima. O endereço vem do OpenStreetMap.
- Fica em **Ajustes › Histórico de viagens**, protegido por Face ID (ou código do iPhone).
- Os registros ficam no **Keychain do iCloud**: criptografados de ponta a ponta, acessíveis só por este
  app e sincronizados entre os aparelhos da mesma conta com "Senhas e Chaves" ligado no iCloud.
  CloudKit e iCloud Drive exigiriam conta paga de desenvolvedor; o Keychain funciona com o time gratuito.
- Os itens ficam presos ao Team ID e ao Bundle ID: se um dos dois mudar, o app novo não enxerga
  o histórico antigo.

## Observações

- A Live Activity é atualizada no máximo uma vez por segundo e só quando algum valor muda.
- No CarPlay e no Apple Watch (mesmo formato `.small`; a Apple não diz ao widget qual dos dois está
  mostrando) aparecem a velocidade, a placa do limite, a rua e duas informações escolhidas em
  **Ajustes › CarPlay e Apple Watch**: tempo, distância, força G, altitude, temperatura do iPhone ou
  nada. No relógio a velocidade pode atrasar.
- **Iniciar** e **Parar viagem** têm uma contagem de 3 segundos; tocar de novo cancela. Sair do app
  durante a contagem para iniciar começa a viagem na hora.
- Os modos de segundo plano `fetch` e `processing` ficam ligados de propósito, junto com `location`.
- No CarPlay ela não é interativa; para parar a viagem, use o app no iPhone.
- Rua e limite: © colaboradores do OpenStreetMap. Quando a via não tem limite cadastrado, o app
  estima pelo tipo de via (CTB) e a placa aparece tracejada. Sempre obedeça à sinalização.
