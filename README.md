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
- Somente polegar levantado: clique esquerdo
- Somente mindinho levantado: clique direito
- Pinca com polegar + indicador: pega/arrasta
- Abrir a pinca polegar + indicador: solta
- Indicador + dedo medio apontando para cima: scroll para cima
- Indicador + dedo medio apontando para baixo: scroll para baixo
- Indicador + dedo medio apontando para os lados: scroll horizontal
- Duas maos afastando: zoom in
- Duas maos aproximando: zoom out
- Mao fora da camera: pausa o controle

## Cuidados importantes

- Criar suavizacao para o cursor nao tremer
- Definir uma zona morta para evitar cliques acidentais
- Ter uma tecla de emergencia para pausar o sistema
- Comecar com uma unica mao antes de gestos mais avancados

## Como rodar

Antes de rodar, instale Python 3.11+ pelo site oficial e marque a opcao `Add python.exe to PATH`.

Agora o projeto ja tem um ambiente `.venv` pronto nesta maquina.

No PowerShell, dentro desta pasta:

```powershell
.\run.ps1
```

Ou de dois cliques em `start.bat`.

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
