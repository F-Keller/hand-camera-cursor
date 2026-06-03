import math
import threading
import time
from dataclasses import dataclass
import tkinter as tk

import cv2
import mediapipe as mp
import numpy as np
import pyautogui


CAMERA_INDEX = 0
FRAME_WIDTH = 960
FRAME_HEIGHT = 540

CURSOR_SMOOTHING = 0.22
DEAD_ZONE_PIXELS = 8
DWELL_CLICK_SECONDS = 3.0
DWELL_RADIUS_PIXELS = 24
DWELL_COOLDOWN_SECONDS = 1.0

PINCH_MIN_CHANGE = 0.045
PINCH_COOLDOWN_SECONDS = 0.35


class ControlPanel:
    def __init__(self) -> None:
        self.paused = threading.Event()
        self.stopped = threading.Event()
        self._thread = threading.Thread(target=self._run, daemon=True)

    def start(self) -> None:
        self._thread.start()

    def toggle_pause(self) -> None:
        if self.paused.is_set():
            self.paused.clear()
        else:
            self.paused.set()

    def is_paused(self) -> bool:
        return self.paused.is_set()

    def is_stopped(self) -> bool:
        return self.stopped.is_set()

    def stop(self) -> None:
        self.stopped.set()

    def _run(self) -> None:
        root = tk.Tk()
        root.title("Hand Camera Cursor")
        root.geometry("260x150+40+40")
        root.resizable(False, False)
        root.attributes("-topmost", True)

        status_var = tk.StringVar()
        button_var = tk.StringVar()

        def refresh_labels() -> None:
            is_paused = self.paused.is_set()
            status_var.set("Camera pausada" if is_paused else "Camera controlando cursor")
            button_var.set("Retomar camera" if is_paused else "Pausar camera")
            if not self.stopped.is_set():
                root.after(150, refresh_labels)
            else:
                root.destroy()

        def close() -> None:
            self.stopped.set()
            root.destroy()

        tk.Label(root, textvariable=status_var, font=("Segoe UI", 11)).pack(pady=(18, 8))
        tk.Button(root, textvariable=button_var, command=self.toggle_pause, width=22, height=2).pack(pady=4)
        tk.Button(root, text="Fechar programa", command=close, width=22).pack(pady=(8, 0))

        root.protocol("WM_DELETE_WINDOW", close)
        refresh_labels()
        root.mainloop()


@dataclass
class CursorState:
    x: float = 0.0
    y: float = 0.0
    dwell_x: float = 0.0
    dwell_y: float = 0.0
    dwell_started_at: float = 0.0
    last_click_at: float = 0.0
    last_pinch_distance: float | None = None
    last_zoom_at: float = 0.0


def distance(a, b) -> float:
    return math.hypot(a.x - b.x, a.y - b.y)


def normalized_to_screen(x: float, y: float, screen_width: int, screen_height: int) -> tuple[int, int]:
    # The camera is mirrored, so moving the hand right feels like moving the cursor right.
    screen_x = int(np.interp(x, [0.08, 0.92], [0, screen_width]))
    screen_y = int(np.interp(y, [0.10, 0.90], [0, screen_height]))
    return screen_x, screen_y


def move_cursor(state: CursorState, target_x: int, target_y: int) -> tuple[int, int]:
    if state.x == 0 and state.y == 0:
        state.x = target_x
        state.y = target_y

    state.x += (target_x - state.x) * CURSOR_SMOOTHING
    state.y += (target_y - state.y) * CURSOR_SMOOTHING

    if math.hypot(target_x - state.x, target_y - state.y) > DEAD_ZONE_PIXELS:
        pyautogui.moveTo(int(state.x), int(state.y), duration=0)

    return int(state.x), int(state.y)


def handle_dwell_click(state: CursorState, cursor_x: int, cursor_y: int, now: float) -> bool:
    if state.dwell_started_at == 0:
        state.dwell_x = cursor_x
        state.dwell_y = cursor_y
        state.dwell_started_at = now
        return False

    moved = math.hypot(cursor_x - state.dwell_x, cursor_y - state.dwell_y)
    if moved > DWELL_RADIUS_PIXELS:
        state.dwell_x = cursor_x
        state.dwell_y = cursor_y
        state.dwell_started_at = now
        return False

    if now - state.dwell_started_at >= DWELL_CLICK_SECONDS:
        if now - state.last_click_at >= DWELL_COOLDOWN_SECONDS:
            pyautogui.click()
            state.last_click_at = now
            state.dwell_started_at = now
            return True

    return False


def handle_pinch_zoom(state: CursorState, landmarks, now: float) -> str | None:
    thumb_tip = landmarks[4]
    index_tip = landmarks[8]
    pinch_distance = distance(thumb_tip, index_tip)

    if state.last_pinch_distance is None:
        state.last_pinch_distance = pinch_distance
        return None

    delta = pinch_distance - state.last_pinch_distance
    state.last_pinch_distance = pinch_distance

    if abs(delta) < PINCH_MIN_CHANGE or now - state.last_zoom_at < PINCH_COOLDOWN_SECONDS:
        return None

    if delta > 0:
        pyautogui.hotkey("ctrl", "+")
        state.last_zoom_at = now
        return "zoom in"

    pyautogui.hotkey("ctrl", "-")
    state.last_zoom_at = now
    return "zoom out"


def draw_status(frame, text: str, y: int, color=(40, 220, 120)) -> None:
    cv2.putText(frame, text, (18, y), cv2.FONT_HERSHEY_SIMPLEX, 0.7, color, 2, cv2.LINE_AA)


def main() -> None:
    pyautogui.FAILSAFE = True
    screen_width, screen_height = pyautogui.size()
    control_panel = ControlPanel()
    control_panel.start()

    hands_module = mp.solutions.hands
    drawing_module = mp.solutions.drawing_utils

    cap = cv2.VideoCapture(CAMERA_INDEX)
    cap.set(cv2.CAP_PROP_FRAME_WIDTH, FRAME_WIDTH)
    cap.set(cv2.CAP_PROP_FRAME_HEIGHT, FRAME_HEIGHT)

    if not cap.isOpened():
        raise RuntimeError("Nao foi possivel abrir a camera.")

    state = CursorState()
    last_action = "pronto"

    with hands_module.Hands(
        max_num_hands=1,
        model_complexity=1,
        min_detection_confidence=0.65,
        min_tracking_confidence=0.65,
    ) as hands:
        while True:
            ok, frame = cap.read()
            if not ok:
                break

            frame = cv2.flip(frame, 1)
            rgb = cv2.cvtColor(frame, cv2.COLOR_BGR2RGB)
            results = hands.process(rgb)
            now = time.monotonic()

            key = cv2.waitKey(1) & 0xFF
            if key == ord("q"):
                break
            if key == ord("p"):
                control_panel.toggle_pause()
                last_action = "pausado" if control_panel.is_paused() else "ativo"
            if control_panel.is_stopped():
                break

            paused = control_panel.is_paused()
            if not paused and results.multi_hand_landmarks:
                hand_landmarks = results.multi_hand_landmarks[0]
                landmarks = hand_landmarks.landmark
                index_tip = landmarks[8]

                target_x, target_y = normalized_to_screen(
                    index_tip.x,
                    index_tip.y,
                    screen_width,
                    screen_height,
                )
                cursor_x, cursor_y = move_cursor(state, target_x, target_y)

                clicked = handle_dwell_click(state, cursor_x, cursor_y, now)
                zoom_action = handle_pinch_zoom(state, landmarks, now)

                if clicked:
                    last_action = "clique por permanencia"
                elif zoom_action:
                    last_action = zoom_action
                else:
                    last_action = "seguindo a mao"

                drawing_module.draw_landmarks(
                    frame,
                    hand_landmarks,
                    hands_module.HAND_CONNECTIONS,
                )
            else:
                state.dwell_started_at = 0
                state.last_pinch_distance = None
                if not paused:
                    last_action = "mao nao detectada"

            draw_status(frame, f"Status: {'pausado' if paused else 'ativo'}", 30)
            draw_status(frame, f"Acao: {last_action}", 62)
            draw_status(frame, "P: pausar | Q: sair | mover mouse ao canto: emergencia", 94, (255, 255, 255))

            cv2.imshow("Hand Camera Cursor", frame)

    cap.release()
    control_panel.stop()
    cv2.destroyAllWindows()


if __name__ == "__main__":
    main()
