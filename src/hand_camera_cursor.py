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
FRAME_WIDTH = 640
FRAME_HEIGHT = 360

CURSOR_SMOOTHING = 0.18
DEAD_ZONE_PIXELS = 10
DWELL_CLICK_SECONDS = 3.0
DWELL_RADIUS_PIXELS = 24
DWELL_COOLDOWN_SECONDS = 1.0
ENABLE_DWELL_CLICK = False

PINCH_MIN_CHANGE = 0.045
PINCH_COOLDOWN_SECONDS = 0.35
PINCH_CLOSE_DISTANCE = 0.035
PINCH_RELEASE_DISTANCE = 0.080
RIGHT_CLICK_COOLDOWN_SECONDS = 0.8
LEFT_CLICK_COOLDOWN_SECONDS = 0.8
SCROLL_COOLDOWN_SECONDS = 0.08
SCROLL_DIRECTION_THRESHOLD = 0.035
SCROLL_AMOUNT = 6
HORIZONTAL_SCROLL_AMOUNT = 5
FIST_SCROLL_RELEASE_SECONDS = 0.25
TWO_HAND_ZOOM_MIN_CHANGE = 0.085
TWO_HAND_ZOOM_ARM_SECONDS = 0.65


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
    drag_active: bool = False
    last_right_click_at: float = 0.0
    last_left_click_at: float = 0.0
    scroll_anchor_x: float | None = None
    scroll_anchor_y: float | None = None
    fist_scroll_last_seen_at: float = 0.0
    last_scroll_at: float = 0.0
    last_two_hand_distance: float | None = None
    two_hand_started_at: float = 0.0


def distance(a, b) -> float:
    return math.hypot(a.x - b.x, a.y - b.y)


def is_finger_extended(landmarks, tip_id: int, pip_id: int) -> bool:
    return landmarks[tip_id].y < landmarks[pip_id].y


def is_thumb_extended(landmarks) -> bool:
    return abs(landmarks[4].x - landmarks[17].x) > abs(landmarks[3].x - landmarks[17].x) + 0.035


def finger_states(landmarks) -> dict[str, bool]:
    return {
        "thumb": is_thumb_extended(landmarks),
        "index": is_finger_extended(landmarks, 8, 6),
        "middle": is_finger_extended(landmarks, 12, 10),
        "ring": is_finger_extended(landmarks, 16, 14),
        "pinky": is_finger_extended(landmarks, 20, 18),
    }


def closed_fist(landmarks) -> bool:
    states = finger_states(landmarks)
    return not states["index"] and not states["middle"] and not states["ring"] and not states["pinky"]


def thumb_only(landmarks) -> bool:
    states = finger_states(landmarks)
    return states["thumb"] and not states["index"] and not states["middle"] and not states["ring"] and not states["pinky"]


def pinky_only(landmarks) -> bool:
    states = finger_states(landmarks)
    return states["pinky"] and not states["thumb"] and not states["index"] and not states["middle"] and not states["ring"]


def reset_gesture_state(state: CursorState) -> None:
    if state.drag_active:
        pyautogui.mouseUp()
        state.drag_active = False
    state.dwell_started_at = 0
    state.last_pinch_distance = None
    state.scroll_anchor_x = None
    state.scroll_anchor_y = None
    state.last_two_hand_distance = None
    state.two_hand_started_at = 0.0


def normalized_to_screen(x: float, y: float, screen_width: int, screen_height: int) -> tuple[int, int]:
    # The camera is mirrored, so moving the hand right feels like moving the cursor right.
    screen_x = int(np.interp(x, [0.08, 0.92], [0, screen_width]))
    screen_y = int(np.interp(y, [0.10, 0.90], [0, screen_height]))
    return screen_x, screen_y


def palm_center(landmarks) -> tuple[float, float]:
    points = [landmarks[0], landmarks[5], landmarks[9], landmarks[13], landmarks[17]]
    return sum(point.x for point in points) / len(points), sum(point.y for point in points) / len(points)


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


def handle_drag(state: CursorState, landmarks) -> str | None:
    thumb_tip = landmarks[4]
    index_tip = landmarks[8]
    pinch_distance = distance(thumb_tip, index_tip)

    if not state.drag_active and pinch_distance <= PINCH_CLOSE_DISTANCE:
        pyautogui.mouseDown()
        state.drag_active = True
        state.dwell_started_at = 0
        return "pegando / arrastando"

    if state.drag_active:
        if pinch_distance >= PINCH_RELEASE_DISTANCE:
            pyautogui.mouseUp()
            state.drag_active = False
            return "soltou"
        return "arrastando"

    return None


def handle_left_click(state: CursorState, landmarks, now: float) -> str | None:
    if not thumb_only(landmarks):
        return None

    if now - state.last_left_click_at < LEFT_CLICK_COOLDOWN_SECONDS:
        return None

    pyautogui.click()
    state.last_left_click_at = now
    state.dwell_started_at = 0
    return "clique esquerdo"


def handle_right_click(state: CursorState, landmarks, now: float) -> str | None:
    if not pinky_only(landmarks):
        return None

    if now - state.last_right_click_at < RIGHT_CLICK_COOLDOWN_SECONDS:
        return None

    pyautogui.rightClick()
    state.last_right_click_at = now
    state.dwell_started_at = 0
    return "clique direito"


def handle_scroll(state: CursorState, landmarks, now: float) -> str | None:
    if not closed_fist(landmarks) or state.drag_active:
        if now - state.fist_scroll_last_seen_at > FIST_SCROLL_RELEASE_SECONDS:
            state.scroll_anchor_x = None
            state.scroll_anchor_y = None
        return None

    state.fist_scroll_last_seen_at = now
    current_x, current_y = palm_center(landmarks)
    if state.scroll_anchor_x is None or state.scroll_anchor_y is None:
        state.scroll_anchor_x = current_x
        state.scroll_anchor_y = current_y
        return "modo scroll punho"

    if now - state.last_scroll_at < SCROLL_COOLDOWN_SECONDS:
        return "modo scroll punho"

    dx = current_x - state.scroll_anchor_x
    dy = current_y - state.scroll_anchor_y

    if abs(dx) < SCROLL_DIRECTION_THRESHOLD and abs(dy) < SCROLL_DIRECTION_THRESHOLD:
        return "modo scroll punho"

    if abs(dy) >= abs(dx):
        if dy < 0:
            pyautogui.scroll(SCROLL_AMOUNT)
            action = "punho scroll para cima"
        else:
            pyautogui.scroll(-SCROLL_AMOUNT)
            action = "punho scroll para baixo"
    else:
        horizontal_amount = HORIZONTAL_SCROLL_AMOUNT if dx > 0 else -HORIZONTAL_SCROLL_AMOUNT
        if hasattr(pyautogui, "hscroll"):
            pyautogui.hscroll(horizontal_amount)
        else:
            pyautogui.keyDown("shift")
            pyautogui.scroll(horizontal_amount)
            pyautogui.keyUp("shift")
        action = "punho scroll para direita" if dx > 0 else "punho scroll para esquerda"

    state.scroll_anchor_x = current_x
    state.scroll_anchor_y = current_y
    state.last_scroll_at = now
    return action


def handle_two_hand_zoom(state: CursorState, multi_hand_landmarks, now: float) -> str | None:
    if len(multi_hand_landmarks) < 2:
        state.last_two_hand_distance = None
        state.two_hand_started_at = 0.0
        return None

    first_index = multi_hand_landmarks[0].landmark[8]
    second_index = multi_hand_landmarks[1].landmark[8]
    two_hand_distance = distance(first_index, second_index)

    if state.two_hand_started_at == 0:
        state.two_hand_started_at = now
        state.last_two_hand_distance = two_hand_distance
        return "duas maos detectadas"

    if now - state.two_hand_started_at < TWO_HAND_ZOOM_ARM_SECONDS:
        state.last_two_hand_distance = two_hand_distance
        return "zoom duas maos armado"

    delta = two_hand_distance - state.last_two_hand_distance
    state.last_two_hand_distance = two_hand_distance

    if abs(delta) < TWO_HAND_ZOOM_MIN_CHANGE or now - state.last_zoom_at < PINCH_COOLDOWN_SECONDS:
        return "duas maos: zoom"

    if delta > 0:
        pyautogui.hotkey("ctrl", "+")
        state.last_zoom_at = now
        return "zoom in duas maos"

    pyautogui.hotkey("ctrl", "-")
    state.last_zoom_at = now
    return "zoom out duas maos"


def draw_status(frame, text: str, y: int, color=(40, 220, 120)) -> None:
    cv2.putText(frame, text, (18, y), cv2.FONT_HERSHEY_SIMPLEX, 0.7, color, 2, cv2.LINE_AA)


def main() -> None:
    pyautogui.FAILSAFE = True
    pyautogui.PAUSE = 0
    pyautogui.MINIMUM_DURATION = 0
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
        max_num_hands=2,
        model_complexity=0,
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
                multi_hand_landmarks = results.multi_hand_landmarks
                hand_landmarks = multi_hand_landmarks[0]
                landmarks = hand_landmarks.landmark
                index_tip = landmarks[8]

                target_x, target_y = normalized_to_screen(
                    index_tip.x,
                    index_tip.y,
                    screen_width,
                    screen_height,
                )
                cursor_x, cursor_y = move_cursor(state, target_x, target_y)

                two_hand_action = handle_two_hand_zoom(state, multi_hand_landmarks, now)
                left_click_action = None
                right_click_action = None
                drag_action = None
                scroll_action = None
                clicked = False

                if len(multi_hand_landmarks) == 1:
                    left_click_action = handle_left_click(state, landmarks, now)
                    right_click_action = None if left_click_action else handle_right_click(state, landmarks, now)
                    drag_action = None if left_click_action or right_click_action else handle_drag(state, landmarks)
                    scroll_action = None if drag_action or left_click_action or right_click_action else handle_scroll(state, landmarks, now)
                    if ENABLE_DWELL_CLICK and not drag_action and not scroll_action and not left_click_action and not right_click_action:
                        clicked = handle_dwell_click(state, cursor_x, cursor_y, now)
                else:
                    if state.drag_active:
                        pyautogui.mouseUp()
                        state.drag_active = False
                    state.dwell_started_at = 0
                    state.scroll_anchor_y = None

                if left_click_action:
                    last_action = left_click_action
                elif right_click_action:
                    last_action = right_click_action
                elif drag_action:
                    last_action = drag_action
                elif scroll_action:
                    last_action = scroll_action
                elif clicked:
                    last_action = "clique por permanencia"
                elif two_hand_action:
                    last_action = two_hand_action
                else:
                    last_action = "seguindo a mao"

                for visible_hand in multi_hand_landmarks:
                    drawing_module.draw_landmarks(
                        frame,
                        visible_hand,
                        hands_module.HAND_CONNECTIONS,
                    )
            else:
                reset_gesture_state(state)
                if not paused:
                    last_action = "mao nao detectada"

            draw_status(frame, f"Status: {'pausado' if paused else 'ativo'}", 30)
            draw_status(frame, f"Acao: {last_action}", 62)
            draw_status(frame, "P: pausar | Q: sair | canto da tela: emergencia", 94, (255, 255, 255))
            draw_status(frame, "Pinca indicador: arrastar | polegar: esquerdo | mindinho: direito", 126, (255, 255, 255))
            draw_status(frame, "Punho fechado + arrastar: scroll | 2 maos afastam/aproximam: zoom", 158, (255, 255, 255))

            cv2.imshow("Hand Camera Cursor", frame)

    cap.release()
    control_panel.stop()
    cv2.destroyAllWindows()


if __name__ == "__main__":
    main()
