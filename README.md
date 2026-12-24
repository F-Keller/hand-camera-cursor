# Hand Camera Cursor

Projeto para controlar o cursor do computador usando camera e movimentos da mao.

## E possivel?

Sim. A melhor maneira e usar visao computacional para detectar pontos da mao em tempo real e traduzir gestos em comandos do sistema.

## Melhor abordagem para MVP

- Python
- OpenCV para capturar a webcam
- MediaPipe Hands para rastrear mao e dedos
- PyAutoGUI para mover o cursor, clicar, rolar e executar atalhos

## Gestos

- Movimento da mao: move o cursor
- Mao aberta: clique esquerdo
- Indicador + dedo medio levantados em V: tambem faz clique esquerdo
- Somente mindinho levantado: clique direito
- Anelar + mindinho levantados: tambem faz clique direito
- Pinca com polegar + indicador: pega/arrasta
- Abrir a pinca polegar + indicador: solta
- Punho totalmente fechado: arma o scroll
- Punho fechado + passar da posicao inicial: confirma a direcao do scroll
- Manter punho fechado: continua o scroll naquela direcao
- Abrir a mao: para o scroll
- Pinca nas duas maos + afastar: zoom in
- Pinca nas duas maos + aproximar: zoom out
- Mao fora da camera: pausa o controle

As acoes principais usam uma confirmacao visual de 1 segundo com um radar sobre o cursor.
O painel flutuante mostra a acao atual, progresso e dedos reconhecidos; a camera fica apenas para diagnostico visual da captura.

## Cuidados importantes

- Criar suavizacao para o cursor nao tremer
- Definir uma zona morta para evitar cliques acidentais
- Ter uma tecla de emergencia para pausar o sistema
- Comecar com uma unica mao antes de gestos mais avancados
- Durante drag and drop, o cursor usa a palma, media movel e zona morta maior para evitar tremedeira
- Para soltar o drag, a pinca precisa abrir por alguns frames seguidos

## Como rodar

Antes de rodar, instale Python 3.11+ pelo site oficial e marque a opcao `Add python.exe to PATH`.

Agora o projeto ja tem um ambiente `.venv` pronto nesta maquina.

No PowerShell, dentro desta pasta:

```powershell
.\run.ps1
```

Ou de dois cliques em `start.bat`.

## App de VR (celular no VRBox)

O app Android em `android-webview` mostra a sala pela camera, janelas presas no ambiente e usa so as maos como controle. Nao ha setas, botao OK nem controle externo.

| Gesto | O que faz |
| --- | --- |
| Juntar polegar e indicador e soltar | Clica |
| Segurar a pinca e arrastar a pagina | Rola |
| Segurar a barra embaixo da janela e arrastar | Move a janela |
| Segurar um canto da janela e arrastar | Muda o tamanho |
| Segurar a pinca no vazio e arrastar | Gira todas as janelas |
| Palma virada para voce + pinca | Abre o menu |
| Palma virada para voce + segurar a pinca ate o anel fechar | Traz tudo de volta para a frente |
| Tocar as teclas no ar com o indicador | Digita, com as duas maos |

A pinca so vale quando os dedos partem de abertos. Fechar a mao, ou entrar na tela com os dedos ja juntos, nao clica. A mao aparece na frente das janelas, que ficam translucidas em volta dela.

O teclado abre sozinho ao tocar em um campo de texto. Tambem da para digitar com a pinca, apontando para a tecla. Em `Ajustes` ficam a forca do toque e da pinca, a camera usada, o ajuste das lentes e as medicoes de desempenho.

Codigo:

- `core/`: gestos, janelas, teclado e desenho em Java puro, sem Android. E o que os testes em `app/src/test` exercitam com uma mao simulada.
- Classes ao lado de `core/`: camera, MediaPipe, paginas web, musica, fotos e tela.

Para gerar o APK em `work\hand-camera-ar-debug.apk` (JDK 17, Android SDK e Gradle 8.13+):

```powershell
.\build-apk.ps1
```

Para rodar todas as verificacoes, com instalacao no celular se houver um no USB:

```powershell
.\tools\run-vr-checks.ps1
```

## MVP Mobile AR

Tambem existe um MVP mobile para testar a ideia de objetos flutuantes pela camera do celular.

```powershell
.\start-ar.ps1
```

Depois acesse pelo celular usando o IP do computador na mesma rede:

```text
http://IP_DO_COMPUTADOR:8787
```

O MVP atual permite:

- abrir a camera do celular
- conectar no agente desktop local
- enviar imagens, videos e audios para a biblioteca do PC
- enviar imagens, videos e audios escolhidos no proprio celular
- colar links do YouTube, Chrome ou outros sites e fixa-los como paineis flutuantes
- escolher um arquivo e fixa-lo como objeto flutuante na camera
- remover o objeto pelo botao `x`
- usar pinca com uma mao sobre uma imagem para mover
- usar pinca com as duas maos para aumentar/diminuir imagem

Para acesso fora da rede local, use um tunel como Cloudflare Tunnel ou Tailscale apontando para a porta `8787`.

Observacao: navegadores mobile nao permitem acessar diretamente abas de outros apps, arquivos privados de apps ou a interface nativa do YouTube/Chrome. Para isso, a etapa seguinte deve ser um app nativo Android/iOS com Share Target, captura de tela autorizada e integracao mais profunda com o sistema.

Gestos no mobile AR:

- Pinca com uma mao perto da imagem: seleciona e move
- Duas pincas, uma em cada mao: redimensiona/zoom
- Um dedo na tela sobre a imagem: move como fallback
- Dois dedos na tela sobre a imagem: redimensiona como fallback
- Durante manipulacao, a imagem fica um pouco transparente para facilitar ver a mao na camera
- O ponto branco/azul na tela mostra a mao rastreada; azul indica pinca ativa
- A mao detectada pela camera traseira e recortada e desenhada por cima das imagens para simular oclusao
- O app considera a imagem selecionada como alvo da pinca mesmo quando a deteccao estiver um pouco deslocada
- Se os gestos nao iniciarem automaticamente no celular, toque no botao `Gestos`
- Toque em `360` para ativar a ancoragem espacial por orientacao do celular
- Com `360` ativo, a imagem fica presa a uma direcao do ambiente: ao girar o celular ela sai da tela e volta quando voce olha para o mesmo ponto

Limitacao atual: o modo `360` usa giroscopio/orientacao do aparelho, entao ancora rotacao em 360 graus, mas ainda nao faz SLAM/ARCore com profundidade e translacao real como Meta Quest. A etapa seguinte para isso e WebXR/ARCore ou app nativo.
Ou manualmente:

```powershell
python -m venv .venv
.\.venv\Scripts\python.exe -m pip install -r requirements.txt
.\.venv\Scripts\python.exe .\src\hand_camera_cursor.py
```

## Controles

- janela `Hand Camera Cursor`: botao para pausar/retomar a camera
- `P`: pausa ou retoma o controle
- `Q`: fecha o programa
- mover o mouse para um dos cantos da tela: emergencia do PyAutoGUI

## Proxima etapa

Testar com a sua webcam e ajustar sensibilidade, suavizacao, tempo de clique e limites da area de captura.
