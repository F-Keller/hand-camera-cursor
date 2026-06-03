import math
import threading
import time
from dataclasses import dataclass
from dataclasses import field
import tkinter as tk
import ctypes
from collections import deque

import cv2
import mediapipe as mp
import numpy as np
import pyautogui


CAMERA_INDEX = 0
FRAME_WIDTH = 640
FRAME_HEIGHT = 360

CURSOR_SMOOTHING = 0.42
DRAG_CURSOR_SMOOTHING = 0.24
NORMAL_DEAD_ZONE_PIXELS = 12
DRAG_DEAD_ZONE_PIXELS = 22
POSITION_HISTORY_SIZE = 5
ACTION_HOLD_SECONDS = 1.0
ACTION_FLASH_SECONDS = 0.45
CLICK_STABLE_RADIUS_PIXELS = 55
DWELL_CLICK_SECONDS = 3.0
DWELL_RADIUS_PIXELS = 24
DWELL_COOLDOWN_SECONDS = 1.0
ENABLE_DWELL_CLICK = False

PINCH_MIN_CHANGE = 0.045
PINCH_COOLDOWN_SECONDS = 0.35
PINCH_CLOSE_DISTANCE = 0.035
PINCH_RELEASE_DISTANCE = 0.080
DRAG_RELEASE_FRAMES = 5
RIGHT_CLICK_COOLDOWN_SECONDS = 0.8
LEFT_CLICK_COOLDOWN_SECONDS = 0.8
SCROLL_COOLDOWN_SECONDS = 0.05
SCROLL_DIRECTION_THRESHOLD = 0.040
SCROLL_AMOUNT = 12
HORIZONTAL_SCROLL_AMOUNT = 9
FIST_SCROLL_RELEASE_SECONDS = 0.25
TWO_HAND_ZOOM_MIN_CHANGE = 0.085
TWO_HAND_ZOOM_MIN_CHANGE_PINCH = 0.050
TWO_HAND_PINCH_DISTANCE = 0.065


class ControlPanel:
    def __init__(self) -> None:
        self.paused = threading.Event()
        self.stopped = threading.Event()
        self._lock = threading.Lock()
        self._radar: tuple[int, int, str, float] | None = None
        self._activity: tuple[str, float, str] = ("pronto", 0.0, "-")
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

    def set_radar(self, x: int, y: int, action: str, progress: float) -> None:
        with self._lock:
            self._radar = (x, y, action, max(0.0, min(progress, 1.0)))

    def clear_radar(self) -> None:
        with self._lock:
            self._radar = None

    def set_activity(self, action: str, progress: float = 0.0, fingers: str = "-") -> None:
        with self._lock:
            self._activity = (action, max(0.0, min(progress, 1.0)), fingers)

    def _get_radar(self) -> tuple[int, int, str, float] | None:
        with self._lock:
            return self._radar

    def _get_activity(self) -> tuple[str, float, str]:
        with self._lock:
            return self._activity

    def _make_click_through(self, window: tk.Toplevel) -> None:
        hwnd = window.winfo_id()
        style = ctypes.windll.user32.GetWindowLongW(hwnd, -20)
        ctypes.windll.user32.SetWindowLongW(hwnd, -20, style | 0x80000 | 0x20)

    def _run(self) -> None:
        root = tk.Tk()
        root.title("Hand Camera Cursor")
        root.geometry("320x230+40+40")
        root.resizable(False, False)
        root.attributes("-topmost", True)

        status_var = tk.StringVar()
        button_var = tk.StringVar()
        action_var = tk.StringVar(value="Acao: pronto")
        progress_var = tk.StringVar(value="Progresso: 0%")
        fingers_var = tk.StringVar(value="Dedos: -")

        def refresh_labels() -> None:
            is_paused = self.paused.is_set()
            action, progress, fingers = self._get_activity()
            status_var.set("Camera pausada" if is_paused else "Camera controlando cursor")
            button_var.set("Retomar camera" if is_paused else "Pausar camera")
            action_var.set(f"Acao: {action}")
            progress_var.set(f"Progresso: {int(progress * 100)}%")
            fingers_var.set(f"Dedos: {fingers}")
            if not self.stopped.is_set():
                root.after(150, refresh_labels)
            else:
                root.destroy()

        def close() -> None:
            self.stopped.set()
            root.destroy()

        tk.Label(root, textvariable=status_var, font=("Segoe UI", 11, "bold")).pack(pady=(16, 6))
        tk.Label(root, textvariable=action_var, font=("Segoe UI", 10)).pack(anchor="w", padx=18)
        tk.Label(root, textvariable=progress_var, font=("Segoe UI", 10)).pack(anchor="w", padx=18)
        tk.Label(root, textvariable=fingers_var, font=("Segoe UI", 10)).pack(anchor="w", padx=18, pady=(0, 8))
        tk.Button(root, textvariable=button_var, command=self.toggle_pause, width=22, height=2).pack(pady=4)
        tk.Button(root, text="Fechar programa", command=close, width=22).pack(pady=(8, 0))

        overlay_size = 190
        overlay = tk.Toplevel(root)
        overlay.overrideredirect(True)
        overlay.attributes("-topmost", True)
        overlay.attributes("-transparentcolor", "black")
        overlay.geometry(f"{overlay_size}x{overlay_size}+0+0")
        overlay.withdraw()
        canvas = tk.Canvas(overlay, width=overlay_size, height=overlay_size, bg="black", highlightthickness=0)
        canvas.pack(fill="both", expand=True)
        overlay.update_idletasks()
        self._make_click_through(overlay)

        def refresh_radar() -> None:
            canvas.delete("all")
            radar = self._get_radar()
            if radar:
                x, y, action, progress = radar
                left = max(x - overlay_size // 2, 0)
                top = max(y - overlay_size // 2, 0)
                overlay.geometry(f"{overlay_size}x{overlay_size}+{left}+{top}")
                overlay.deiconify()
                radius = 38
                local_x = overlay_size // 2
                local_y = overlay_size // 2
                canvas.create_oval(
                    local_x - radius,
                    local_y - radius,
                    local_x + radius,
                    local_y + radius,
                    outline="white",
                    width=2,
                )
                canvas.create_arc(
                    local_x - radius,
                    local_y - radius,
                    local_x + radius,
                    local_y + radius,
                    start=90,
                    extent=-360 * progress,
                    outline="#1edcff",
                    width=5,
                    style="arc",
                )
                canvas.create_oval(local_x - 5, local_y - 5, local_x + 5, local_y + 5, fill="#1edcff", outline="")
                canvas.create_text(
                    local_x,
                    local_y - 58,
                    text="Confirmando",
                    fill="white",
                    font=("Segoe UI", 9, "bold"),
                )
                canvas.create_text(
                    local_x,
                    local_y - 42,
                    text=action,
                    fill="#1edcff",
                    font=("Segoe UI", 10, "bold"),
                )
                canvas.create_text(
                    local_x,
                    local_y + 54,
                    text=f"{int(progress * 100)}%",
                    fill="#1edcff",
                    font=("Segoe UI", 9, "bold"),
                )
            else:
                overlay.withdraw()
            if not self.stopped.is_set():
                root.after(33, refresh_radar)

        root.protocol("WM_DELETE_WINDOW", close)
        refresh_labels()
        refresh_radar()
        root.mainloop()


@dataclass
class CursorState:
    x: float = 0.0
    y: float = 0.0
    last_sent_x: int = 0
    last_sent_y: int = 0
    position_history: deque = field(default_factory=lambda: deque(maxlen=POSITION_HISTORY_SIZE))
    dwell_x: float = 0.0
    dwell_y: float = 0.0
    dwell_started_at: float = 0.0
    last_click_at: float = 0.0
    last_pinch_distance: float | None = None
    last_zoom_at: float = 0.0
    drag_active: bool = False
    drag_release_frames: int = 0
    last_right_click_at: float = 0.0
    last_left_click_at: float = 0.0
    scroll_anchor_x: float | None = None
    scroll_anchor_y: float | None = None
    fist_scroll_last_seen_at: float = 0.0
    last_scroll_at: float = 0.0
    last_two_hand_distance: float | None = None
    two_hand_started_at: float = 0.0
    zoom_active: bool = False
    pending_action: str | None = None
    pending_started_at: float = 0.0
    pending_frame_point: tuple[int, int] | None = None
    scroll_active_direction: str | None = None
    feedback_action: str | None = None
    feedback_until: float = 0.0


def distance(a, b) -> float:
    return math.hypot(a.x - b.x, a.y - b.y)


def landmark_distance(landmarks, first_id: int, second_id: int) -> float:
    return math.hypot(
        landmarks[first_id].x - landmarks[second_id].x,
        landmarks[first_id].y - landmarks[second_id].y,
    )


def is_finger_extended(landmarks, tip_id: int, pip_id: int) -> bool:
    wrist_to_tip = landmark_distance(landmarks, 0, tip_id)
    wrist_to_pip = landmark_distance(landmarks, 0, pip_id)
    return wrist_to_tip > wrist_to_pip * 1.12


def is_thumb_extended(landmarks) -> bool:
    wrist_to_tip = landmark_distance(landmarks, 0, 4)
    wrist_to_ip = landmark_distance(landmarks, 0, 3)
    index_mcp_to_thumb = landmark_distance(landmarks, 5, 4)
    index_mcp_to_thumb_ip = landmark_distance(landmarks, 5, 3)
    return wrist_to_tip > wrist_to_ip * 1.08 and index_mcp_to_thumb > index_mcp_to_thumb_ip * 1.05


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
    return not states["thumb"] and not states["index"] and not states["middle"] and not states["ring"] and not states["pinky"]


def index_middle_only(landmarks) -> bool:
    states = finger_states(landmarks)
    return states["index"] and states["middle"] and not states["ring"] and not states["pinky"]


def open_palm(landmarks) -> bool:
    states = finger_states(landmarks)
    return states["index"] and states["middle"] and states["ring"] and states["pinky"]


def left_click_gesture(landmarks) -> bool:
    return open_palm(landmarks) or index_middle_only(landmarks)


def pinky_only(landmarks) -> bool:
    states = finger_states(landmarks)
    return states["pinky"] and not states["thumb"] and not states["index"] and not states["middle"] and not states["ring"]


def right_click_gesture(landmarks) -> bool:
    states = finger_states(landmarks)
    pinky_only_gesture = states["pinky"] and not states["thumb"] and not states["index"] and not states["middle"] and not states["ring"]
    ring_pinky_gesture = states["ring"] and states["pinky"] and not states["index"] and not states["middle"]
    return pinky_only_gesture or ring_pinky_gesture


def reset_gesture_state(state: CursorState) -> None:
    if state.drag_active:
        pyautogui.mouseUp()
        state.drag_active = False
    state.drag_release_frames = 0
    state.position_history.clear()
    state.dwell_started_at = 0
    state.last_pinch_distance = None
    state.scroll_anchor_x = None
    state.scroll_anchor_y = None
    state.scroll_active_direction = None
    state.last_two_hand_distance = None
    state.two_hand_started_at = 0.0
    state.zoom_active = False
    state.pending_action = None
    state.pending_started_at = 0.0
    state.pending_frame_point = None


def confirm_action(state: CursorState, action: str | None, now: float, frame_point: tuple[int, int] | None) -> bool:
    if action is None:
        state.pending_action = None
        state.pending_started_at = 0.0
        state.pending_frame_point = None
        return False

    if state.pending_action != action:
        state.pending_action = action
        state.pending_started_at = now
        state.pending_frame_point = frame_point
        return False

    if action in {"clique esquerdo", "clique direito"} and state.pending_frame_point and frame_point:
        moved = math.hypot(frame_point[0] - state.pending_frame_point[0], frame_point[1] - state.pending_frame_point[1])
        if moved > CLICK_STABLE_RADIUS_PIXELS:
            state.pending_started_at = now
            state.pending_frame_point = frame_point
            return False

    state.pending_frame_point = frame_point
    return now - state.pending_started_at >= ACTION_HOLD_SECONDS


def clear_pending_action(state: CursorState) -> None:
    state.pending_action = None
    state.pending_started_at = 0.0
    state.pending_frame_point = None


def flash_action(state: CursorState, action: str, now: float) -> None:
    state.feedback_action = action
    state.feedback_until = now + ACTION_FLASH_SECONDS


def normalized_to_screen(x: float, y: float, screen_width: int, screen_height: int) -> tuple[int, int]:
    # The camera is mirrored, so moving the hand right feels like moving the cursor right.
    screen_x = int(np.interp(x, [0.08, 0.92], [0, screen_width]))
    screen_y = int(np.interp(y, [0.10, 0.90], [0, screen_height]))
    return screen_x, screen_y


def palm_center(landmarks) -> tuple[float, float]:
    points = [landmarks[0], landmarks[5], landmarks[9], landmarks[13], landmarks[17]]
    return sum(point.x for point in points) / len(points), sum(point.y for point in points) / len(points)


def cursor_anchor(landmarks, state: CursorState) -> tuple[float, float]:
    thumb_tip = landmarks[4]
    index_tip = landmarks[8]
    pinch_distance = distance(thumb_tip, index_tip)
    if state.drag_active or closed_fist(landmarks) or pinch_distance <= PINCH_RELEASE_DISTANCE:
        return palm_center(landmarks)
    return landmarks[8].x, landmarks[8].y


def average_position(state: CursorState, target_x: int, target_y: int) -> tuple[float, float]:
    state.position_history.append((target_x, target_y))
    avg_x = sum(point[0] for point in state.position_history) / len(state.position_history)
    avg_y = sum(point[1] for point in state.position_history) / len(state.position_history)
    return avg_x, avg_y


def move_cursor(state: CursorState, target_x: int, target_y: int) -> tuple[int, int]:
    target_x, target_y = average_position(state, target_x, target_y)
    smoothing = DRAG_CURSOR_SMOOTHING if state.drag_active else CURSOR_SMOOTHING
    dead_zone = DRAG_DEAD_ZONE_PIXELS if state.drag_active else NORMAL_DEAD_ZONE_PIXELS

    if state.x == 0 and state.y == 0:
        state.x = target_x
        state.y = target_y
        state.last_sent_x = int(target_x)
        state.last_sent_y = int(target_y)

    state.x += (target_x - state.x) * smoothing
    state.y += (target_y - state.y) * smoothing

    next_x = int(state.x)
    next_y = int(state.y)
    if math.hypot(next_x - state.last_sent_x, next_y - state.last_sent_y) >= dead_zone:
        pyautogui.moveTo(int(state.x), int(state.y), duration=0)
        state.last_sent_x = next_x
        state.last_sent_y = next_y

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
        return "arrastar"

    if state.drag_active:
        if pinch_distance >= PINCH_RELEASE_DISTANCE:
            state.drag_release_frames += 1
            if state.drag_release_frames >= DRAG_RELEASE_FRAMES:
                pyautogui.mouseUp()
                state.drag_active = False
                state.drag_release_frames = 0
                state.position_history.clear()
                return "soltou"
            return "soltando"
        state.drag_release_frames = 0
        return "arrastando"

    return None


def handle_left_click(state: CursorState, landmarks, now: float) -> str | None:
    if not left_click_gesture(landmarks):
        return None

    if now - state.last_left_click_at < LEFT_CLICK_COOLDOWN_SECONDS:
        return None

    return "clique esquerdo"


def handle_right_click(state: CursorState, landmarks, now: float) -> str | None:
    if not right_click_gesture(landmarks):
        return None

    if now - state.last_right_click_at < RIGHT_CLICK_COOLDOWN_SECONDS:
        return None

    return "clique direito"


def choose_primary_hand(state: CursorState, multi_hand_landmarks, screen_width: int, screen_height: int):
    if len(multi_hand_landmarks) == 1 or state.x == 0 and state.y == 0:
        return multi_hand_landmarks[0]

    best_hand = multi_hand_landmarks[0]
    best_distance = float("inf")
    for hand_landmarks in multi_hand_landmarks:
        index_tip = hand_landmarks.landmark[8]
        screen_x, screen_y = normalized_to_screen(index_tip.x, index_tip.y, screen_width, screen_height)
        cursor_distance = math.hypot(screen_x - state.x, screen_y - state.y)
        if cursor_distance < best_distance:
            best_distance = cursor_distance
            best_hand = hand_landmarks
    return best_hand


def get_scroll_direction(state: CursorState, landmarks, now: float) -> str | None:
    if not closed_fist(landmarks) or state.drag_active:
        if now - state.fist_scroll_last_seen_at > FIST_SCROLL_RELEASE_SECONDS:
            state.scroll_anchor_x = None
            state.scroll_anchor_y = None
            state.scroll_active_direction = None
        return None

    state.fist_scroll_last_seen_at = now
    current_x, current_y = palm_center(landmarks)
    if state.scroll_anchor_x is None or state.scroll_anchor_y is None:
        state.scroll_anchor_x = current_x
        state.scroll_anchor_y = current_y
        return "modo scroll punho"

    if state.scroll_active_direction:
        return state.scroll_active_direction

    dx = current_x - state.scroll_anchor_x
    dy = current_y - state.scroll_anchor_y

    if abs(dx) < SCROLL_DIRECTION_THRESHOLD and abs(dy) < SCROLL_DIRECTION_THRESHOLD:
        return "modo scroll punho"

    if abs(dy) >= abs(dx):
        return "scroll para cima" if dy < 0 else "scroll para baixo"

    return "scroll para direita" if dx > 0 else "scroll para esquerda"


def perform_scroll_direction(direction: str, now: float, state: CursorState) -> str:
    if now - state.last_scroll_at < SCROLL_COOLDOWN_SECONDS:
        return f"punho {direction}"

    if direction == "scroll para cima":
        pyautogui.scroll(SCROLL_AMOUNT)
    elif direction == "scroll para baixo":
        pyautogui.scroll(-SCROLL_AMOUNT)
    else:
        horizontal_amount = HORIZONTAL_SCROLL_AMOUNT if direction == "scroll para direita" else -HORIZONTAL_SCROLL_AMOUNT
        if hasattr(pyautogui, "hscroll"):
            pyautogui.hscroll(horizontal_amount)
        else:
            pyautogui.keyDown("shift")
            pyautogui.scroll(horizontal_amount)
            pyautogui.keyUp("shift")

    state.last_scroll_at = now
    return f"punho {direction}"


def pinch_center(landmarks) -> tuple[float, float] | None:
    thumb_tip = landmarks[4]
    index_tip = landmarks[8]
    if distance(thumb_tip, index_tip) > TWO_HAND_PINCH_DISTANCE:
        return None
    return (thumb_tip.x + index_tip.x) / 2, (thumb_tip.y + index_tip.y) / 2


def handle_two_hand_zoom(state: CursorState, multi_hand_landmarks, now: float) -> str | None:
    if len(multi_hand_landmarks) < 2:
        state.last_two_hand_distance = None
        state.zoom_active = False
        return None

    first_center = pinch_center(multi_hand_landmarks[0].landmark)
    second_center = pinch_center(multi_hand_landmarks[1].landmark)
    if first_center is None or second_center is None:
        state.last_two_hand_distance = None
        state.zoom_active = False
        return None

    two_hand_distance = math.hypot(first_center[0] - second_center[0], first_center[1] - second_center[1])

    if not state.zoom_active:
        state.last_two_hand_distance = two_hand_distance
        return "pinça dupla zoom"

    if state.last_two_hand_distance is None:
        state.last_two_hand_distance = two_hand_distance
        return "zoom pinça ativa"

    delta = two_hand_distance - state.last_two_hand_distance
    state.last_two_hand_distance = two_hand_distance

    if abs(delta) < TWO_HAND_ZOOM_MIN_CHANGE_PINCH or now - state.last_zoom_at < PINCH_COOLDOWN_SECONDS:
        return "zoom pinça ativa"

    if delta > 0:
        pyautogui.hotkey("ctrl", "+")
        state.last_zoom_at = now
        return "zoom in pinça dupla"

    pyautogui.hotkey("ctrl", "-")
    state.last_zoom_at = now
    return "zoom out pinça dupla"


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

    cap = cv2.VideoCapture(CAMERA_INDEX, cv2.CAP_DSHOW)
    cap.set(cv2.CAP_PROP_FRAME_WIDTH, FRAME_WIDTH)
    cap.set(cv2.CAP_PROP_FRAME_HEIGHT, FRAME_HEIGHT)
    cap.set(cv2.CAP_PROP_FPS, 30)
    cap.set(cv2.CAP_PROP_BUFFERSIZE, 1)

    if not cap.isOpened():
        raise RuntimeError("Nao foi possivel abrir a camera.")

    state = CursorState()
    last_action = "pronto"

    with hands_module.Hands(
        max_num_hands=2,
        model_complexity=0,
        min_detection_confidence=0.55,
        min_tracking_confidence=0.55,
    ) as hands:
        while True:
            ok, frame = cap.read()
            if not ok:
                break

            frame = cv2.flip(frame, 1)
            rgb = cv2.cvtColor(frame, cv2.COLOR_BGR2RGB)
            rgb.flags.writeable = False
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
            active_fingers = "-"
            if not paused and results.multi_hand_landmarks:
                multi_hand_landmarks = results.multi_hand_landmarks
                hand_landmarks = choose_primary_hand(state, multi_hand_landmarks, screen_width, screen_height)
                landmarks = hand_landmarks.landmark
                index_tip = landmarks[8]
                states = finger_states(landmarks)
                active_fingers = " ".join(name for name, active in states.items() if active) or "nenhum"
                anchor_x, anchor_y = cursor_anchor(landmarks, state)

                target_x, target_y = normalized_to_screen(
                    anchor_x,
                    anchor_y,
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
                    scroll_direction = None if drag_action or left_click_action or right_click_action else get_scroll_direction(state, landmarks, now)

                    pending_action = left_click_action or right_click_action or drag_action
                    if scroll_direction and scroll_direction != "modo scroll punho" and not state.scroll_active_direction:
                        pending_action = scroll_direction

                    if pending_action and confirm_action(state, pending_action, now, (cursor_x, cursor_y)):
                        if pending_action == "clique esquerdo":
                            pyautogui.click()
                            state.last_left_click_at = now
                            state.dwell_started_at = 0
                            left_click_action = pending_action
                            flash_action(state, "OK esquerdo", now)
                        elif pending_action == "clique direito":
                            pyautogui.rightClick()
                            state.last_right_click_at = now
                            state.dwell_started_at = 0
                            right_click_action = pending_action
                            flash_action(state, "OK direito", now)
                        elif pending_action == "arrastar":
                            pyautogui.mouseDown()
                            state.drag_active = True
                            state.drag_release_frames = 0
                            state.position_history.clear()
                            state.dwell_started_at = 0
                            drag_action = "pegando / arrastando"
                            flash_action(state, "OK arrastar", now)
                        elif pending_action.startswith("scroll para"):
                            state.scroll_active_direction = pending_action
                            scroll_action = perform_scroll_direction(pending_action, now, state)
                            flash_action(state, "OK scroll", now)
                        clear_pending_action(state)
                    elif state.scroll_active_direction:
                        scroll_action = perform_scroll_direction(state.scroll_active_direction, now, state)
                    elif scroll_direction == "modo scroll punho":
                        scroll_action = scroll_direction
                        clear_pending_action(state)
                    elif not pending_action:
                        clear_pending_action(state)

                    if ENABLE_DWELL_CLICK and not drag_action and not scroll_action and not left_click_action and not right_click_action:
                        clicked = handle_dwell_click(state, cursor_x, cursor_y, now)
                else:
                    if state.drag_active:
                        pyautogui.mouseUp()
                        state.drag_active = False
                    state.dwell_started_at = 0
                    state.scroll_anchor_x = None
                    state.scroll_anchor_y = None
                    state.scroll_active_direction = None
                    if two_hand_action == "pinça dupla zoom":
                        if confirm_action(state, two_hand_action, now, (cursor_x, cursor_y)):
                            state.zoom_active = True
                            state.last_two_hand_distance = None
                            two_hand_action = "zoom pinça ativo"
                            flash_action(state, "OK zoom", now)
                            clear_pending_action(state)
                    elif two_hand_action is None:
                        clear_pending_action(state)

                if state.pending_action:
                    last_action = f"confirmando {state.pending_action}"
                elif left_click_action:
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

                if state.pending_action:
                    progress = (now - state.pending_started_at) / ACTION_HOLD_SECONDS
                    control_panel.set_radar(cursor_x, cursor_y, state.pending_action, progress)
                elif state.feedback_action and now < state.feedback_until:
                    control_panel.set_radar(cursor_x, cursor_y, state.feedback_action, 1.0)
                else:
                    state.feedback_action = None
                    control_panel.clear_radar()

                for visible_hand in multi_hand_landmarks:
                    drawing_module.draw_landmarks(
                        frame,
                        visible_hand,
                        hands_module.HAND_CONNECTIONS,
                    )
            else:
                reset_gesture_state(state)
                control_panel.clear_radar()
                if not paused:
                    last_action = "mao nao detectada"

            if state.pending_action:
                panel_progress = (now - state.pending_started_at) / ACTION_HOLD_SECONDS
                control_panel.set_activity(f"confirmando {state.pending_action}", panel_progress, active_fingers)
            elif state.feedback_action and now < state.feedback_until:
                control_panel.set_activity(state.feedback_action, 1.0, active_fingers)
            else:
                control_panel.set_activity(last_action, 0.0, active_fingers)

            draw_status(frame, f"Status: {'pausado' if paused else 'ativo'}", 30)
            draw_status(frame, "P: pausar | Q: sair | canto da tela: emergencia", 62, (255, 255, 255))
            draw_status(frame, "Drag usa palma + estabilidade contra tremedeira", 94, (255, 255, 255))

            cv2.imshow("Hand Camera Cursor", frame)

    cap.release()
    control_panel.stop()
    cv2.destroyAllWindows()


if __name__ == "__main__":
    main()
