"""
Spatial Audio System for Directional Feedback
Provides 3D audio cues for visually impaired navigation
"""

import numpy as np
from typing import Optional, Tuple, Dict, Any
from dataclasses import dataclass
from enum import Enum
import threading
import queue
import time

try:
    import pygame
    from pygame import mixer
    PYGAME_AVAILABLE = True
except ImportError:
    PYGAME_AVAILABLE = False

try:
    import pyttsx3
    PYTTSX3_AVAILABLE = True
except ImportError:
    PYTTSX3_AVAILABLE = False

class AudioPriority(Enum):
    LOW = 0
    NORMAL = 1
    HIGH = 2
    CRITICAL = 3

@dataclass
class SpatialAudioCue:
    """Represents a spatial audio cue with direction and priority."""
    message: str
    direction: str  # left, right, center, behind
    distance: float  # 0.0 to 1.0 (close to far)
    priority: AudioPriority
    sound_type: str = "speech"  # speech, beep, alert

class SpatialAudioEngine:
    """
    Engine for spatial audio feedback.
    Positions audio in 3D space to indicate direction.
    """
    
    # Direction to stereo pan mapping (-1.0 = left, 1.0 = right)
    DIRECTION_PAN = {
        'left': -0.8,
        'center': 0.0,
        'right': 0.8,
        'behind': 0.0,
        'front': 0.0
    }
    
    # Priority-based volume multipliers
    PRIORITY_VOLUME = {
        AudioPriority.LOW: 0.5,
        AudioPriority.NORMAL: 0.7,
        AudioPriority.HIGH: 0.9,
        AudioPriority.CRITICAL: 1.0
    }
    
    def __init__(self):
        self.audio_queue: queue.PriorityQueue = queue.PriorityQueue()
        self.is_running = False
        self.audio_thread: Optional[threading.Thread] = None
        self.tts_engine = None
        
        self._initialize_audio()
    
    def _initialize_audio(self):
        """Initialize audio systems."""
        if PYGAME_AVAILABLE:
            try:
                pygame.mixer.init(frequency=22050, size=-16, channels=2, buffer=512)
            except Exception as e:
                print(f"Warning: Could not initialize pygame mixer: {e}")
        
        if PYTTSX3_AVAILABLE:
            try:
                self.tts_engine = pyttsx3.init()
                self.tts_engine.setProperty('rate', 180)  # Slightly faster for alerts
                self.tts_engine.setProperty('volume', 0.9)
            except Exception as e:
                print(f"Warning: Could not initialize TTS engine: {e}")
    
    def start(self):
        """Start the audio processing thread."""
        if not self.is_running:
            self.is_running = True
            self.audio_thread = threading.Thread(target=self._audio_loop, daemon=True)
            self.audio_thread.start()
    
    def stop(self):
        """Stop the audio processing thread."""
        self.is_running = False
        if self.audio_thread:
            self.audio_thread.join(timeout=1.0)
    
    def _audio_loop(self):
        """Main audio processing loop."""
        while self.is_running:
            try:
                # Get next audio cue (with timeout to allow checking is_running)
                priority, cue = self.audio_queue.get(timeout=0.1)
                self._play_spatial_audio(cue)
            except queue.Empty:
                continue
            except Exception as e:
                print(f"Audio error: {e}")
    
    def queue_audio(self, cue: SpatialAudioCue):
        """Add an audio cue to the queue."""
        # Use negative priority for max-heap behavior (higher priority = processed first)
        self.audio_queue.put((-cue.priority.value, cue))
    
    def _play_spatial_audio(self, cue: SpatialAudioCue):
        """Play audio with spatial positioning."""
        if cue.sound_type == "speech":
            self._speak_with_spatial(cue)
        elif cue.sound_type == "beep":
            self._play_spatial_beep(cue)
        elif cue.sound_type == "alert":
            self._play_alert_sound(cue)
    
    def _speak_with_spatial(self, cue: SpatialAudioCue):
        """Speak message with directional cue prefix."""
        if not self.tts_engine:
            return
        
        # Add directional prefix for non-center directions
        direction_prefix = ""
        if cue.direction == "left":
            direction_prefix = "Left: "
        elif cue.direction == "right":
            direction_prefix = "Right: "
        elif cue.direction == "behind":
            direction_prefix = "Behind: "
        
        full_message = f"{direction_prefix}{cue.message}"
        
        try:
            self.tts_engine.say(full_message)
            self.tts_engine.runAndWait()
        except Exception as e:
            print(f"TTS error: {e}")
    
    def _play_spatial_beep(self, cue: SpatialAudioCue):
        """Play a directional beep sound."""
        if not PYGAME_AVAILABLE:
            return
        
        try:
            # Generate beep tone
            frequency = 800 if cue.priority == AudioPriority.CRITICAL else 600
            duration = 0.15
            sample_rate = 22050
            
            t = np.linspace(0, duration, int(sample_rate * duration), False)
            tone = np.sin(2 * np.pi * frequency * t) * 32767 * 0.5
            
            # Apply spatial panning
            pan = self.DIRECTION_PAN.get(cue.direction, 0.0)
            left_vol = 1.0 - max(0, pan)
            right_vol = 1.0 + min(0, pan)
            
            stereo = np.column_stack((tone * left_vol, tone * right_vol)).astype(np.int16)
            
            sound = pygame.sndarray.make_sound(stereo)
            volume = self.PRIORITY_VOLUME.get(cue.priority, 0.7)
            sound.set_volume(volume)
            sound.play()
            
            # Wait for sound to finish
            time.sleep(duration + 0.05)
        except Exception as e:
            print(f"Beep error: {e}")
    
    def _play_alert_sound(self, cue: SpatialAudioCue):
        """Play urgent alert sound followed by speech."""
        # Play attention-grabbing beep first
        self._play_spatial_beep(SpatialAudioCue(
            message="",
            direction=cue.direction,
            distance=cue.distance,
            priority=AudioPriority.CRITICAL,
            sound_type="beep"
        ))
        
        # Then speak the message
        time.sleep(0.1)
        self._speak_with_spatial(cue)
    
    def speak_immediate(self, message: str, direction: str = "center", 
                        priority: AudioPriority = AudioPriority.HIGH):
        """Immediately speak a message with spatial audio."""
        cue = SpatialAudioCue(
            message=message,
            direction=direction,
            distance=0.5,
            priority=priority,
            sound_type="speech"
        )
        self._play_spatial_audio(cue)
    
    def play_alert(self, message: str, direction: str, 
                   priority: AudioPriority = AudioPriority.HIGH):
        """Queue an alert with beep and speech."""
        cue = SpatialAudioCue(
            message=message,
            direction=direction,
            distance=0.3,
            priority=priority,
            sound_type="alert"
        )
        self.queue_audio(cue)


# Singleton instance
_audio_engine: Optional[SpatialAudioEngine] = None

def get_spatial_audio_engine() -> SpatialAudioEngine:
    """Get or create singleton spatial audio engine."""
    global _audio_engine
    if _audio_engine is None:
        _audio_engine = SpatialAudioEngine()
        _audio_engine.start()
    return _audio_engine
