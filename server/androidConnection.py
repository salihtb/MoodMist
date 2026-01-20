# Python
from flask import Flask, request, jsonify
import base64
import os
import json
import emotion_detection 

app = Flask(__name__)

# Define a directory to save uploads (optional but good practice)
UPLOAD_FOLDER = 'uploads'
if not os.path.exists(UPLOAD_FOLDER):
    os.makedirs(UPLOAD_FOLDER)

# Define the path for the device configuration file
DEVICE_CONFIG_FILE = 'device_config.json' # Using JSON format as requested

# Fixed spray settings for each dominant emotion
# sprayDuration = how long to spray (seconds)
# sprayPeriod = how long to wait between sprays (seconds)
# sessionDuration = total session time (minutes)
EMOTION_SPRAY_SETTINGS = {
    "happy": {"sprayDuration": 40, "sprayPeriod": 20, "sessionDuration": 30},
    "sad": {"sprayDuration": 45, "sprayPeriod": 15, "sessionDuration": 30},
    "angry": {"sprayDuration": 40, "sprayPeriod": 20, "sessionDuration": 30},
    "neutral": {"sprayDuration": 30, "sprayPeriod": 30, "sessionDuration": 45},
}

# Demo mode tracking
demo_mode_active = False
demo_mode_song_id = None
demo_mode_stopped = False  # When True, reject new demo-mood requests until a new demo song is explicitly selected

# Demo song identifiers (to detect when user switches to non-demo song)
DEMO_SONG_ARTISTS = [
    "barış manço",
    "hans zimmer", 
    "manga",
    "model"
]

def get_device_config():
    """Reads device configuration from JSON file, creates a default if not found."""
    try:
        with open(DEVICE_CONFIG_FILE, 'r', encoding='utf-8') as f:
            config_data = json.load(f)
            # Ensure the loaded data has the expected top-level keys
            if "deviceOn" not in config_data or "emotions" not in config_data:
                print(f"Warning: {DEVICE_CONFIG_FILE} is missing expected keys. Using default structure.")
                return {"deviceOn": False, "emotions": []}
            return config_data
    except FileNotFoundError:
        # Default configuration if the file doesn't exist
        return {"deviceOn": False, "emotions": []}
    except json.JSONDecodeError:
        print(f"Warning: {DEVICE_CONFIG_FILE} is corrupted or not valid JSON. Using default config.")
        return {"deviceOn": False, "emotions": []}


def save_device_config(config):
    """Saves device configuration to JSON file."""
    with open(DEVICE_CONFIG_FILE, 'w', encoding='utf-8') as f:
        json.dump(config, f, indent=2) # Using indent=2 to match user's example format


def apply_dominant_emotion_config(calculated_emotions: dict, is_demo: bool = False) -> dict:
    """
    Find the dominant emotion and apply fixed spray settings.
    is_demo: If True, ESP32 will keep pin ON continuously without spray cycle.
    Returns the updated config and dominant emotion info.
    """
    if not calculated_emotions:
        return None, None
    
    # Find dominant emotion (highest value)
    dominant_emotion = max(calculated_emotions, key=calculated_emotions.get)
    dominant_value = calculated_emotions[dominant_emotion]
    
    print(f"[DEBUG] Dominant emotion: {dominant_emotion} (value: {dominant_value})")
    
    # Get fixed settings for this emotion
    settings = EMOTION_SPRAY_SETTINGS.get(dominant_emotion.lower())
    if not settings:
        print(f"[DEBUG] No fixed settings for '{dominant_emotion}', using neutral")
        settings = EMOTION_SPRAY_SETTINGS["neutral"]
    
    print(f"[DEBUG] Applying fixed settings: sprayDuration={settings['sprayDuration']}s, sprayPeriod={settings['sprayPeriod']}s, session={settings['sessionDuration']}min")
    
    # Update device config - only the dominant emotion is active
    config = get_device_config()
    for emotion_config in config["emotions"]:
        emotion_name = emotion_config["name"].lower()
        if emotion_name == dominant_emotion.lower():
            emotion_config["isActive"] = True
            emotion_config["sprayDuration"] = settings["sprayDuration"]
            emotion_config["sprayPeriod"] = settings["sprayPeriod"]
        else:
            emotion_config["isActive"] = False
    
    # Add session duration to config - but NOT in demo mode (don't change existing session)
    if not is_demo:
        config["sessionDuration"] = settings["sessionDuration"]
    # In demo mode, don't modify sessionDuration - keep existing value
    
    config["dominantEmotion"] = dominant_emotion
    config["demoMode"] = is_demo  # Demo mode: ESP32 keeps pin ON continuously without spray cycle
    
    save_device_config(config)
    
    return config, dominant_emotion

@app.route('/upload-photo', methods=['POST'])
def upload_photo():
    if not request.is_json:
        return jsonify({"error": "Request must be JSON"}), 415

    data = request.get_json()
    if not data:
        return jsonify({'error': 'No JSON body provided'}), 400

    photo_data = data.get('photo')
    if not photo_data:
        return jsonify({'error': 'No photo field provided'}), 400

    try:
        if isinstance(photo_data, str) and photo_data.startswith("data:image"):
            _, encoded_data = photo_data.split(',', 1)
            photo_data = encoded_data

        image_bytes = base64.b64decode(photo_data)

        # Get optional song info for OpenAI mood detection
        song_artist = data.get('songArtist')  # e.g., "Adele"
        song_track = data.get('songTrack')    # e.g., "Someone Like You"
        song_genre = data.get('songGenre', 'Unknown')  # e.g., "Pop, Soul"
        heart_rate = data.get('heartRate', latest_heart_rate)
        
        # DEBUG: Print what we received
        print(f"[DEBUG] Song info: artist='{song_artist}', track='{song_track}', genre='{song_genre}'")
        print(f"[DEBUG] Raw heartRate from request: {heart_rate}")
        
        # Get mood from OpenAI if song info is provided
        spotify_mood = None
        if song_artist and song_track:
            from openai_mood import analyze_song_mood
            spotify_mood = analyze_song_mood(song_artist, song_track, song_genre)
            print(f"[DEBUG] OpenAI returned mood: '{spotify_mood}'")
        
        if heart_rate:
            heart_rate = int(heart_rate)

        # Calculate main emotions with all available sources
        from emotion_calculation import calculate_main_emotions
        # Disable demo mode when user uploads a photo
        global demo_mode_active, demo_mode_song_id, demo_mode_stopped
        if demo_mode_active:
            print("[DEBUG] Photo uploaded - disabling demo mode")
        demo_mode_active = False
        demo_mode_stopped = False  # Allow new demo songs to start immediately
        demo_mode_song_id = None   # Clear any previous demo song ID
        
        calculated_emotions = calculate_main_emotions(
            image_bytes=image_bytes,
            spotify_label=spotify_mood,
            heart_rate=heart_rate
        )
        print(f"Calculated emotions: {calculated_emotions}")

        if "error" in calculated_emotions:
            return jsonify({'error': calculated_emotions["error"]}), 400

        # Convert np.float32 values to native float
        calculated_emotions = {k: float(v) for k, v in calculated_emotions.items()}

        # Apply fixed spray settings based on dominant emotion
        config, dominant = apply_dominant_emotion_config(calculated_emotions)
        
        return jsonify({
            'message': 'Photo processed and device configuration updated',
            'calculated_emotions': calculated_emotions,
            'dominantEmotion': dominant,
            'spraySettings': EMOTION_SPRAY_SETTINGS.get(dominant.lower()) if dominant else None
        }), 200

    except base64.binascii.Error as e:
        return jsonify({'error': f'Invalid base64 data: {str(e)}'}), 400
    except Exception as e:
        print(f"Error in /upload-photo: {str(e)}")
        return jsonify({'error': f'An error occurred during photo processing: {str(e)}'}), 500

# Global variable to store the latest heart rate
latest_heart_rate = 0

@app.route('/upload-heart-rate', methods=['POST'])
def upload_heart_rate():
    global latest_heart_rate
    if not request.is_json:
        return jsonify({"error": "Request must be JSON"}), 415
    
    data = request.get_json()
    if not data or 'heartRate' not in data:
        return jsonify({'error': 'Missing heartRate field'}), 400
    
    try:
        latest_heart_rate = int(data['heartRate'])
        print(f"Updated Heart Rate: {latest_heart_rate}")
        return jsonify({'message': 'Heart rate updated', 'heartRate': latest_heart_rate}), 200
    except ValueError:
        return jsonify({'error': 'Invalid heartRate value'}), 400


@app.route('/update-spotify', methods=['POST'])
def update_spotify():
    """
    Update device emotions based on currently playing Spotify song.
    Called automatically when song changes (and music is playing).
    Only uses Spotify data - no face detection.
    """
    if not request.is_json:
        return jsonify({"error": "Request must be JSON"}), 415

    data = request.get_json()
    if not data:
        return jsonify({'error': 'No JSON body provided'}), 400

    # Check if demo mode is active
    global demo_mode_active, demo_mode_song_id, demo_mode_stopped
    
    song_artist = data.get('songArtist')
    song_track = data.get('songTrack')
    song_genre = data.get('songGenre', 'Unknown')
    heart_rate = data.get('heartRate')  # Optional heart rate from watch

    if not song_artist or not song_track:
        return jsonify({'error': 'Missing songArtist or songTrack'}), 400
    
    # If demo mode is active, check if this is a non-demo song
    # Check if client explicitly wants to stop demo mode
    stop_demo_mode = data.get('stopDemoMode', False)
    
    if stop_demo_mode:
        # Client explicitly requested to stop demo mode (e.g., DemoModeService detected non-demo song)
        print(f"[DEBUG] stopDemoMode flag received - disabling demo mode")
        demo_mode_active = False
        demo_mode_stopped = False
        demo_mode_song_id = None
    elif demo_mode_active:
        # Check if artist is NOT one of our demo artists
        is_demo_song = any(demo_artist in song_artist.lower() for demo_artist in DEMO_SONG_ARTISTS)
        
        if not is_demo_song:
            # Different song is playing - disable demo mode
            print(f"[DEBUG] Non-demo song detected: {song_artist} - disabling demo mode")
            demo_mode_active = False
            demo_mode_stopped = False  # Allow new demo songs to start immediately
            demo_mode_song_id = None   # Clear any previous demo song ID
            # Continue processing this song normally
        else:
            # This is a demo song - ignore the auto-update
            print(f"[DEBUG] Spotify auto-update IGNORED (demo mode active)")
            return jsonify({
                'message': 'Ignored - demo mode active',
                'demo_mode': True
            }), 200

    try:
        print(f"[DEBUG] Spotify auto-update: {song_artist} - {song_track} ({song_genre})")
        if heart_rate:
            print(f"[DEBUG] HeartRate received: {heart_rate} bpm")
        
        # Get mood from OpenAI
        from openai_mood import analyze_song_mood
        spotify_mood = analyze_song_mood(song_artist, song_track, song_genre)
        
        if not spotify_mood:
            return jsonify({'error': 'Could not determine song mood'}), 400
        
        print(f"[DEBUG] OpenAI returned mood: '{spotify_mood}'")
        
        # Use calculate_main_emotions for proper fusion with heart rate
        from emotion_calculation import calculate_main_emotions
        
        calculated_emotions = calculate_main_emotions(
            image_bytes=None,  # No face data
            spotify_label=spotify_mood,
            heart_rate=int(heart_rate) if heart_rate else None
        )
        
        if "error" in calculated_emotions:
            # Fallback to spotify-only calculation
            from emotion_calculation import spotify_to_main
            spotify_emotions = spotify_to_main(spotify_mood)
            calculated_emotions = {k: round(v, 2) for k, v in spotify_emotions.items() if v > 0}
        
        print(f"Calculated emotions: {calculated_emotions}")
        
        # Apply fixed spray settings based on dominant emotion
        config, dominant = apply_dominant_emotion_config(calculated_emotions)

        return jsonify({
            'message': 'Spotify mood updated',
            'song': f"{song_artist} - {song_track}",
            'mood': spotify_mood,
            'heartRate': heart_rate,
            'dominantEmotion': dominant,
            'spraySettings': EMOTION_SPRAY_SETTINGS.get(dominant.lower()) if dominant else None,
            'calculated_emotions': calculated_emotions
        }), 200

    except Exception as e:
        print(f"Error in /update-spotify: {str(e)}")
        return jsonify({'error': f'An error occurred: {str(e)}'}), 500


@app.route('/demo-mood', methods=['POST'])
def demo_mood():
    """
    Demo mode endpoint - receives only mood label from timeline.
    No face detection, no heart rate - just apply the mood directly.
    """
    if not request.is_json:
        return jsonify({'error': 'Request must be JSON'}), 415

    data = request.get_json()
    if not data:
        return jsonify({'error': 'No JSON body provided'}), 400

    mood = data.get('mood')
    song_id = data.get('songId')
    current_second = data.get('currentSecond')
    is_paused = data.get('isPaused', False)

    if not mood:
        return jsonify({'error': 'Missing mood parameter'}), 400

    try:
        global demo_mode_active, demo_mode_song_id, demo_mode_stopped
        
        # If demo was externally stopped, only allow a NEW song to restart it
        if demo_mode_stopped:
            if song_id == demo_mode_song_id:
                # Same song trying to continue - reject
                print(f"[DEMO] IGNORED (demo was stopped externally, same song: {song_id})")
                return jsonify({
                    'message': 'Demo mode was stopped',
                    'stopped': True
                }), 200
            else:
                # Different song selected - allow fresh start
                print(f"[DEMO] New song selected: {song_id} - restarting demo mode")
                demo_mode_stopped = False
        
        demo_mode_active = True
        demo_mode_song_id = song_id
        
        # Handle pause - turn off all pins
        if is_paused:
            print(f"[DEMO] Song PAUSED - deactivating all emotions")
            config = get_device_config()
            for emotion_config in config["emotions"]:
                emotion_config["isActive"] = False
            config["demoMode"] = True
            config["demoPaused"] = True
            save_device_config(config)
            return jsonify({
                'message': 'Demo paused - all pins off',
                'paused': True
            }), 200
        
        print(f"[DEMO] Song: {song_id}, Second: {current_second}, Mood: {mood}")
        
        # Create emotion values based on mood (using SPOTIFY_LABEL_TO_MAIN mapping)
        from emotion_calculation import spotify_to_main
        calculated_emotions = spotify_to_main(mood)
        
        # Filter out zero values and round
        calculated_emotions = {k: round(v, 2) for k, v in calculated_emotions.items() if v > 0}
        
        print(f"[DEMO] Calculated emotions: {calculated_emotions}")
        
        # Apply fixed spray settings based on dominant emotion (demo mode = continuous spray)
        config, dominant = apply_dominant_emotion_config(calculated_emotions, is_demo=True)

        return jsonify({
            'message': 'Demo mood applied',
            'mood': mood,
            'dominantEmotion': dominant,
            'spraySettings': EMOTION_SPRAY_SETTINGS.get(dominant.lower()) if dominant else None
        }), 200

    except Exception as e:
        print(f"Error in /demo-mood: {str(e)}")
        return jsonify({'error': f'An error occurred: {str(e)}'}), 500


@app.route('/upload-manual', methods=['POST'])
def upload_manual():
    # Disable demo mode when user uses manual control
    global demo_mode_active, demo_mode_song_id, demo_mode_stopped
    if demo_mode_active:
        print("[DEBUG] Manual control used - disabling demo mode")
    demo_mode_active = False
    demo_mode_stopped = False  # Allow new demo songs to start immediately
    demo_mode_song_id = None   # Clear any previous demo song ID

    if not request.is_json:
        return jsonify({"error": "Request must be JSON"}), 415

    data = request.get_json()
    print(f"Received data: {data}")  # Debugging line to see the received data
    if not data:
        return jsonify({'error': 'No JSON body provided'}), 400

    device_on = data.get('deviceOn')
    emotions_settings = data.get('emotions')

    if device_on is None or not isinstance(device_on, bool):
        return jsonify({'error': 'Invalid or missing "deviceOn" field (must be boolean)'}), 400

    if emotions_settings is None or not isinstance(emotions_settings, list):
        return jsonify({'error': 'Invalid or missing "emotions" field (must be a list)'}), 400

    for i, setting in enumerate(emotions_settings):
        if not isinstance(setting, dict):
            return jsonify({'error': f'Emotion setting at index {i} is not a valid object.'}), 400
        if not all(k in setting for k in ("name", "sprayPeriod", "sprayDuration", "isActive")):
            return jsonify({'error': f'Emotion setting at index {i} is missing one or more required keys (name, sprayPeriod, sprayDuration, isActive)'}), 400
        # Further type checks for each field within an emotion object can be added here if desired
        if not isinstance(setting.get("name"), str):
             return jsonify({'error': f'Emotion setting "name" at index {i} must be a string.'}), 400
        if not isinstance(setting.get("sprayPeriod"), (int, float)): # Allowing int or float
             return jsonify({'error': f'Emotion setting "sprayPeriod" at index {i} must be a number.'}), 400
        if not isinstance(setting.get("sprayDuration"), (int, float)): # Allowing int or float
             return jsonify({'error': f'Emotion setting "sprayDuration" at index {i} must be a number.'}), 400
        if not isinstance(setting.get("isActive"), bool):
             return jsonify({'error': f'Emotion setting "isActive" at index {i} must be a boolean.'}), 400

    try:
        # Create the new configuration directly from the input
        new_config = {
            "deviceOn": device_on,
            "emotions": emotions_settings
        }
        save_device_config(new_config)
        return jsonify({'message': 'Device configuration updated successfully'}), 200
    except Exception as e:
        print(f"Error in /upload-manual: {str(e)}")
        return jsonify({'error': f'An error occurred: {str(e)}'}), 500


@app.route('/device', methods=['GET'])
def get_device_data():
    try:
        config = get_device_config() # This will return the dict with "deviceOn" and "emotions"
        return jsonify(config), 200
    except Exception as e:
        print(f"Error in /device: {str(e)}")
        return jsonify({'error': f'An error occurred: {str(e)}'}), 500


if __name__ == '__main__':
    app.run(host='0.0.0.0', port=5000, debug=True)
