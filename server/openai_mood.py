# OpenAI Song Mood Detection Module
import requests
from typing import Optional

OPENAI_API_KEY = "YOUR_OPENAI_API_KEY"

VALID_MOOD_LABELS = {"happy", "calm", "sad", "angry", "energetic", "neutral", "unknown"}

SYSTEM_PROMPT = """You are a deterministic music mood classifier for a production app.
Internally reason using two latent dimensions:
- Valence (negative to positive)
- Arousal (low to high)

Then output EXACTLY ONE label from the allowed list.
No explanations, no punctuation, no quotes.

Allowed labels:
Happy, Calm, Sad, Angry, Energetic, Neutral, Unknown

Rules:
1) Use public/common perception for widely known tracks.
2) If the track is obscure or ambiguous, prefer Neutral or Unknown.
3) Artist genres are artist-level only; use them as a weak prior.
4) Emotional keywords in the track title are strong signals.
5) Listening context (playlist name) has the highest priority if present.
6) If confidence is below ~60%, output Unknown.
7) Be consistent across identical inputs.

Heuristics (soft guidance):
- High-energy genres → Energetic
- Ballads / love-themed slow tracks → Sad
- Ambient / lo-fi / classical / instrumental → Calm
- Remix/club/edit cues → Energetic
- Acoustic/unplugged cues → Calm
- If heuristics conflict, prioritize:
  context > title emotion > known-track perception > artist persona > genre."""


def analyze_song_mood(artist: str, track: str, genre: str = "Unknown") -> Optional[str]:
    """
    Call OpenAI API to analyze song mood based on artist, track, and genre.
    Returns a mood label (e.g., "Sad", "Happy") or None if fails.
    """
    if not artist or not track:
        print("[DEBUG] OpenAI: Missing artist or track info")
        return None
    
    # Genre-based override: Metal genre → Angry (skip OpenAI call)
    if genre and "metal" in genre.lower():
        print(f"[DEBUG] Metal genre detected: '{genre}' → Angry (override)")
        return "Angry"
    
    user_prompt = f"""Artist: {artist}
Track: {track}
Artist genre (normalized): {genre}
Listening context (optional): None

Return one allowed label only."""

    try:
        response = requests.post(
            "https://api.openai.com/v1/chat/completions",
            headers={
                "Authorization": f"Bearer {OPENAI_API_KEY}",
                "Content-Type": "application/json"
            },
            json={
                "model": "gpt-4.1-mini",
                "messages": [
                    {"role": "system", "content": SYSTEM_PROMPT},
                    {"role": "user", "content": user_prompt}
                ],
                "max_tokens": 10,
                "temperature": 0.1
            },
            timeout=15
        )
        
        if response.status_code == 200:
            result = response.json()
            mood = result.get("choices", [{}])[0].get("message", {}).get("content", "").strip()
            
            # Validate mood is in allowed list
            mood_lower = mood.lower()
            if mood_lower in VALID_MOOD_LABELS:
                print(f"[DEBUG] OpenAI mood detected: '{mood}' for '{artist} - {track}'")
                return mood
            else:
                print(f"[DEBUG] OpenAI returned invalid mood: '{mood}', ignoring")
                return None
        else:
            print(f"[DEBUG] OpenAI API error: {response.status_code} - {response.text[:200]}")
            return None
            
    except requests.exceptions.Timeout:
        print("[DEBUG] OpenAI API timeout")
        return None
    except Exception as e:
        print(f"[DEBUG] OpenAI API exception: {str(e)}")
        return None
