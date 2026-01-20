from __future__ import annotations

import math
from typing import Dict, Optional, Any, Union

import cv2
import numpy as np
from deepface import DeepFace


MAIN_KEYS = ("happy", "angry", "neutral", "sad")

EMOTION_MAPPING = {
    "happy": ["happy"],
    "angry": ["angry"],
    "neutral": ["neutral"],
    "sad": ["sad"],
    "surprise": ["happy", "neutral"],
    "fear": ["sad", "angry"],
    "disgust": ["angry", "neutral"],
}

SPOTIFY_LABEL_TO_MAIN = {
    "happy":     {"happy": 0.80, "neutral": 0.20, "angry": 0.00, "sad": 0.00},
    "calm":      {"neutral": 0.70, "happy": 0.20, "sad": 0.10, "angry": 0.00},
    "sad":       {"sad": 0.80, "neutral": 0.20, "happy": 0.00, "angry": 0.00},
    "angry":     {"angry": 0.75, "neutral": 0.15, "sad": 0.10, "happy": 0.00},
    "energetic": {"happy": 0.65, "angry": 0.15, "neutral": 0.20, "sad": 0.00},
    "neutral":   {"neutral": 0.70, "happy": 0.15, "sad": 0.15, "angry": 0.00},
    "unknown":   {"happy": 0.00, "neutral": 0.00, "sad": 0.00, "angry": 0.00},
}

BASE_WEIGHTS = {"face": 0.45, "spotify": 0.35, "heart": 0.20}


def clamp(x: float, lo: float, hi: float) -> float:
    return max(lo, min(hi, x))


def l2_distance(a: Dict[str, float], b: Dict[str, float]) -> float:
    return math.sqrt(sum((a.get(k, 0.0) - b.get(k, 0.0)) ** 2 for k in MAIN_KEYS))


def compute_reliability(conf: float, x: Dict[str, float], prev: Optional[Dict[str, float]], sigma: float) -> float:
    base = clamp(conf, 0.0, 1.0)
    if not prev:
        return base
    d = l2_distance(x, prev)
    outlier_penalty = math.exp(-(d ** 2) / (2.0 * (sigma ** 2)))
    return base * outlier_penalty


def deepface_to_main(emotions_0_100: Dict[str, float]) -> Dict[str, float]:
    main = {k: 0.0 for k in MAIN_KEYS}
    for emotion, value in emotions_0_100.items():
        if emotion in EMOTION_MAPPING:
            mapped = EMOTION_MAPPING[emotion]
            split_value = float(value) / len(mapped)
            for m in mapped:
                main[m] += split_value
    return main


def scale_0_100_to_0_59(vec: Dict[str, float]) -> Dict[str, float]:
    return {k: clamp((vec.get(k, 0.0) / 100.0) * 59.0, 0.0, 59.0) for k in MAIN_KEYS}


def _clean_spotify_label(label: str) -> str:
    """Clean and normalize spotify mood label for matching."""
    import re
    if not label:
        return ""
    # Remove common prefixes/formatting from OpenAI responses
    cleaned = label.strip()
    # Remove markdown formatting like **word** or *word*
    cleaned = re.sub(r'\*+', '', cleaned)
    # Remove quotes
    cleaned = cleaned.strip('"\'')
    # Remove any leading/trailing punctuation
    cleaned = re.sub(r'^[^\w]+|[^\w]+$', '', cleaned)
    # Remove emoji prefixes (common OpenAI additions)
    cleaned = re.sub(r'^[\U0001F300-\U0001F9FF\s]+', '', cleaned)
    # Convert to lowercase
    cleaned = cleaned.lower().strip()
    return cleaned


def spotify_to_main(label: Optional[str]) -> Dict[str, float]:
    if not label:
        return {k: 0.0 for k in MAIN_KEYS}
    
    key = _clean_spotify_label(label)
    print(f"[DEBUG] spotify_to_main: raw='{label}' -> cleaned='{key}'")
    
    if key not in SPOTIFY_LABEL_TO_MAIN:
        print(f"[DEBUG] WARNING: Label '{key}' not found in SPOTIFY_LABEL_TO_MAIN, falling back to neutral")
    
    weights = SPOTIFY_LABEL_TO_MAIN.get(key, SPOTIFY_LABEL_TO_MAIN["neutral"])
    return {k: 59.0 * float(weights.get(k, 0.0)) for k in MAIN_KEYS}


def spotify_confidence(label: Optional[str]) -> float:
    if not label:
        return 0.0
    key = _clean_spotify_label(label)
    if key == "unknown" or key not in SPOTIFY_LABEL_TO_MAIN:
        return 0.0
    if key == "neutral":
        return 0.55
    return 0.75


def heart_arousal(hr: float, hr_base: float, hr_sigma: float) -> float:
    z = (hr - hr_base) / max(hr_sigma, 1e-6)
    return 1.0 / (1.0 + math.exp(-z))


def heart_bias_vector(
    hr: Optional[float],
    hr_base: float,
    hr_sigma: float,
    prev: Optional[Dict[str, float]],
) -> Dict[str, float]:
    if not hr or hr <= 0:
        return {k: 0.0 for k in MAIN_KEYS}

    a = heart_arousal(float(hr), hr_base, hr_sigma)
    mag = 8.0 * a

    if prev:
        pos = prev.get("happy", 0.0)
        neg = prev.get("sad", 0.0) + prev.get("angry", 0.0)
        valence = (pos - neg) / max(pos + neg + prev.get("neutral", 0.0), 1e-6)
    else:
        valence = 0.0

    if valence >= 0:
        return {"happy": +0.6 * mag, "neutral": -0.5 * mag, "angry": +0.1 * mag, "sad": 0.0}

    return {"happy": 0.0, "neutral": -0.4 * mag, "angry": +0.5 * mag, "sad": +0.3 * mag}


def detect_emotion_from_image(image_bytes: bytes) -> Dict[str, Any]:
    try:
        nparr = np.frombuffer(image_bytes, np.uint8)
        frame = cv2.imdecode(nparr, cv2.IMREAD_COLOR)
        if frame is None:
            return {"error": "Invalid image decode"}

        gray = cv2.cvtColor(frame, cv2.COLOR_BGR2GRAY)

        face_cascade = cv2.CascadeClassifier(
            cv2.data.haarcascades + "haarcascade_frontalface_default.xml"
        )
        faces = face_cascade.detectMultiScale(gray, scaleFactor=1.3, minNeighbors=5)
        if len(faces) == 0:
            return {"error": "No face detected"}

        faces = sorted(faces, key=lambda b: b[2] * b[3], reverse=True)
        (x, y, w, h) = faces[0]
        face = frame[y:y + h, x:x + w]

        result = DeepFace.analyze(
            face,
            actions=["emotion"],
            enforce_detection=False
        )

        emotions = result[0]["emotion"]  # 0..100
        significant = {k: float(v) for k, v in emotions.items() if float(v) > 1.0}

        mx = max(significant.values()) if significant else 0.0
        conf = (mx / 100.0) if mx > 1.0 else float(mx)

        return {
            "emotions": significant,
            "dominant_emotion": result[0].get("dominant_emotion"),
            "confidence": conf,
        }

    except Exception as e:
        return {"error": f"Error: {str(e)}"}


def _fuse_sources(
    sources: Dict[str, Dict[str, float]],
    reliabilities: Dict[str, float],
    prev_state: Optional[Dict[str, float]],
    alpha: float,
    spotify_label: Optional[str] = None,
) -> Dict[str, float]:
    active = [k for k, r in reliabilities.items() if r > 0.0 and k in sources]
    if not active:
        return {}

    # Dynamic weights: boost Spotify when mood is "angry" (DeepFace struggles with angry)
    weights = BASE_WEIGHTS.copy()
    if spotify_label and spotify_label.lower() == "angry" and "spotify" in active:
        weights["spotify"] = 0.55  # Boost from 0.35 to 0.55
        weights["face"] = 0.30     # Reduce face weight accordingly
        print(f"[DEBUG] Angry mood detected - boosting Spotify weight: face={weights['face']}, spotify={weights['spotify']}")

    denom = sum(weights[k] * reliabilities[k] for k in active)
    if denom <= 1e-9:
        fused = {e: sum(sources[k].get(e, 0.0) for k in active) / len(active) for e in MAIN_KEYS}
    else:
        fused = {e: 0.0 for e in MAIN_KEYS}
        for k in active:
            w = (weights[k] * reliabilities[k]) / denom
            for e in MAIN_KEYS:
                fused[e] += w * sources[k].get(e, 0.0)

    if prev_state:
        fused = {e: (1 - alpha) * prev_state.get(e, 0.0) + alpha * fused.get(e, 0.0) for e in MAIN_KEYS}

    return {e: clamp(fused.get(e, 0.0), 0.0, 59.0) for e in MAIN_KEYS}


def _print_debug_face(face_raw: Dict[str, float], face_vec_59: Dict[str, float], dominant: Optional[str]) -> None:
    # Raw DeepFace keys might include more emotions; we only print main-related ones
    raw_main = {k: round(float(face_raw.get(k, 0.0)), 2) for k in MAIN_KEYS}
    print("[DEBUG] Face raw % (0..100-ish):", raw_main, "dominant:", dominant)
    print("[DEBUG] Face main (0..59):       ", {k: round(face_vec_59.get(k, 0.0), 2) for k in MAIN_KEYS})


def _print_debug_spotify(label: Optional[str], spot_vec_59: Dict[str, float]) -> None:
    if not label:
        print("[DEBUG] Spotify: <none>")
        return
    weights = SPOTIFY_LABEL_TO_MAIN.get(label.strip().lower(), SPOTIFY_LABEL_TO_MAIN["neutral"])
    spot_pct = {k: round(100.0 * float(weights.get(k, 0.0)), 2) for k in MAIN_KEYS}
    print(f"[DEBUG] Spotify label: {label}")
    print("[DEBUG] Spotify main % (0..100): ", spot_pct)
    print("[DEBUG] Spotify main (0..59):    ", {k: round(spot_vec_59.get(k, 0.0), 2) for k in MAIN_KEYS})


def calculate_main_emotions(
    image_bytes: Optional[bytes] = None,
    spotify_label: Optional[str] = None,
    heart_rate: Optional[float] = None,
    prev_state: Optional[Dict[str, float]] = None,
    *,
    hr_base: float = 75.0,
    hr_sigma: float = 12.0,
    sigma_outlier: float = 18.0,
    alpha: float = 0.25,
    strict_face: bool = False,
    return_meta: bool = False,
    debug_print: bool = True,   # <-- NEW: prints face+spotify distributions to terminal
) -> Union[Dict[str, float], Dict[str, Any]]:

    sources: Dict[str, Dict[str, float]] = {}
    reliabilities: Dict[str, float] = {}
    used_sources = {"face": False, "spotify": False, "heart": False}

    # ---- Face (optional) ----
    face_raw = {}
    face_vec = {k: 0.0 for k in MAIN_KEYS}
    face_dominant = None

    if image_bytes is not None:
        detected = detect_emotion_from_image(image_bytes)
        if "error" in detected:
            if strict_face:
                return {"error": detected["error"]}
            reliabilities["face"] = 0.0
            if debug_print:
                print("[DEBUG] Face error:", detected["error"])
        else:
            face_raw = detected.get("emotions", {})
            face_dominant = detected.get("dominant_emotion")
            face_conf = float(detected.get("confidence", 0.0))

            face_main_0_100 = deepface_to_main(face_raw)
            face_vec = scale_0_100_to_0_59(face_main_0_100)

            r_face = compute_reliability(face_conf, face_vec, prev_state, sigma_outlier)
            sources["face"] = face_vec
            reliabilities["face"] = r_face
            used_sources["face"] = (r_face > 0.0)

            if debug_print:
                _print_debug_face(face_raw, face_vec, face_dominant)
                print(f"[DEBUG] Face confidence (0..1): {round(face_conf, 3)}, reliability: {round(r_face, 3)}")
    else:
        reliabilities["face"] = 0.0
        if debug_print:
            print("[DEBUG] Face: <none>")

    # ---- Spotify (optional) ----
    spot_vec = {k: 0.0 for k in MAIN_KEYS}
    if spotify_label is not None:
        spot_vec = spotify_to_main(spotify_label)
        spot_conf = spotify_confidence(spotify_label)
        r_spot = compute_reliability(spot_conf, spot_vec, prev_state, sigma_outlier)

        sources["spotify"] = spot_vec
        reliabilities["spotify"] = r_spot
        used_sources["spotify"] = (r_spot > 0.0)

        if debug_print:
            _print_debug_spotify(spotify_label, spot_vec)
            print(f"[DEBUG] Spotify confidence (0..1): {round(spot_conf, 3)}, reliability: {round(r_spot, 3)}")
    else:
        reliabilities["spotify"] = 0.0
        if debug_print:
            print("[DEBUG] Spotify: <none>")

    # ---- Heart (optional) ----
    if heart_rate is not None and heart_rate > 0:
        hb = heart_bias_vector(heart_rate, hr_base, hr_sigma, prev_state)
        r_heart = 0.65

        sources["heart"] = hb
        reliabilities["heart"] = r_heart
        used_sources["heart"] = True

        if debug_print:
            print(f"[DEBUG] Heart rate: {heart_rate} bpm, bias (0..59-space):", {k: round(hb.get(k, 0.0), 2) for k in MAIN_KEYS})
    else:
        reliabilities["heart"] = 0.0
        if debug_print:
            print("[DEBUG] Heart: <none>")

    if not any(used_sources.values()):
        return {"error": "No input sources provided (image_bytes, spotify_label, heart_rate are all missing/invalid)."}

    fused = _fuse_sources(
        sources=sources,
        reliabilities=reliabilities,
        prev_state=prev_state,
        alpha=alpha,
        spotify_label=spotify_label,
    )

    if not fused:
        return {"error": "Fusion failed (no active sources after reliability gating)."}

    fused = {k: round(v, 2) for k, v in fused.items()}
    fused = {k: v for k, v in fused.items() if v > 0}

    if debug_print:
        print("[DEBUG] Used sources:", used_sources)
        print("[DEBUG] Fused emotions (0..59):", fused)

    if return_meta:
        return {"emotions": fused, "used_sources": used_sources}

    return fused
