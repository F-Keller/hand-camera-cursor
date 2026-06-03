# Hand Camera Cursor

Projeto para controlar o cursor do computador usando camera e movimentos da mao.

## E possivel?

Sim. A melhor maneira e usar visao computacional para detectar pontos da mao em tempo real e traduzir gestos em comandos do sistema.

## Melhor abordagem para MVP

- Python
- OpenCV para capturar a webcam
- MediaPipe Hands para rastrear mao e dedos
- PyAutoGUI para mover o cursor, clicar, rolar e executar atalhos

## Gestos iniciais

- Movimento da mao: move o cursor
- Cursor parado por 3 segundos: clique
- Pinca abrindo: zoom in
- Pinca fechando: zoom out
- Mao fora da camera: pausa o controle

## Cuidados importantes

- Criar suavizacao para o cursor nao tremer
- Definir uma zona morta para evitar cliques acidentais
- Ter uma tecla de emergencia para pausar o sistema
- Comecar com uma unica mao antes de gestos mais avancados

## Proxima etapa

Criar um prototipo Python com webcam, rastreamento da mao e movimento basico do cursor.
