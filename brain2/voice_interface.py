"""
Voice Interface for Two-Way Communication
Handles voice input/output using Groq API for processing
"""

import threading
import queue
import time
from typing import Optional, Callable, Dict, Any
from dataclasses import dataclass

try:
    import speech_recognition as sr
    SR_AVAILABLE = True
except ImportError:
    SR_AVAILABLE = False

try:
    import pyttsx3
    PYTTSX3_AVAILABLE = True
except ImportError:
    PYTTSX3_AVAILABLE = False

from .groq_client import get_groq_client
from .spatial_audio import get_spatial_audio_engine, AudioPriority

@dataclass
class VoiceCommand:
    """Represents a voice command from the user."""
    text: str
    confidence: float
    timestamp: float

class VoiceInterface:
    """
    Two-way voice interface for user communication.
    Uses speech recognition for input and TTS for output.
    Processes queries through Groq API.
    """
    
    # Wake words to activate voice commands
    WAKE_WORDS = ["iris", "hey iris", "ok iris", "help"]
    
    # Quick commands that don't need LLM processing
    QUICK_COMMANDS = {
        "stop": "Stopping navigation.",
        "pause": "Navigation paused.",
        "resume": "Resuming navigation.",
        "repeat": None,  # Special handling - repeat last message
        "louder": None,  # Special handling - increase volume
        "quieter": None,  # Special handling - decrease volume
        "where am i": None,  # Special handling - describe surroundings
        "what's ahead": None,  # Special handling - describe what's in front
    }
    
    def __init__(self, context_provider: Optional[Callable[[], Dict[str, Any]]] = None):
        """
        Initialize voice interface.
        
        Args:
            context_provider: Function that returns current environmental context
        """
        self.groq_client = get_groq_client()
        self.audio_engine = get_spatial_audio_engine()
        self.context_provider = context_provider
        
        self.recognizer = None
        self.microphone = None
        self.tts_engine = None
        
        self.is_listening = False
        self.listen_thread: Optional[threading.Thread] = None
        self.command_queue: queue.Queue = queue.Queue()
        self.last_response = ""
        self.volume = 0.8
        
        self._initialize_audio()
    
    def _initialize_audio(self):
        """Initialize speech recognition and TTS."""
        if SR_AVAILABLE:
            try:
                self.recognizer = sr.Recognizer()
                self.recognizer.energy_threshold = 300
                self.recognizer.dynamic_energy_threshold = True
                self.microphone = sr.Microphone()
                
                # Calibrate for ambient noise
                with self.microphone as source:
                    self.recognizer.adjust_for_ambient_noise(source, duration=1)
            except Exception as e:
                print(f"Warning: Could not initialize speech recognition: {e}")
        
        if PYTTSX3_AVAILABLE:
            try:
                self.tts_engine = pyttsx3.init()
                self.tts_engine.setProperty('rate', 170)
                self.tts_engine.setProperty('volume', self.volume)
            except Exception as e:
                print(f"Warning: Could not initialize TTS: {e}")
    
    def start_listening(self):
        """Start background listening for voice commands."""
        if not SR_AVAILABLE or self.recognizer is None:
            print("Speech recognition not available")
            return
        
        if not self.is_listening:
            self.is_listening = True
            self.listen_thread = threading.Thread(target=self._listen_loop, daemon=True)
            self.listen_thread.start()
    
    def stop_listening(self):
        """Stop listening for voice commands."""
        self.is_listening = False
        if self.listen_thread:
            self.listen_thread.join(timeout=2.0)
    
    def _listen_loop(self):
        """Background listening loop."""
        while self.is_listening:
            try:
                with self.microphone as source:
                    audio = self.recognizer.listen(source, timeout=5, phrase_time_limit=10)
                
                try:
                    text = self.recognizer.recognize_google(audio).lower()
                    self._process_voice_input(text)
                except sr.UnknownValueError:
                    pass  # Speech not understood
                except sr.RequestError as e:
                    print(f"Speech recognition error: {e}")
                    
            except sr.WaitTimeoutError:
                pass  # No speech detected
            except Exception as e:
                print(f"Listen error: {e}")
                time.sleep(0.5)
    
    def _process_voice_input(self, text: str):
        """Process recognized voice input."""
        # Check for wake words
        activated = any(wake in text for wake in self.WAKE_WORDS)
        
        if not activated:
            return
        
        # Remove wake word from command
        command = text
        for wake in self.WAKE_WORDS:
            command = command.replace(wake, "").strip()
        
        if not command:
            self.speak("Yes, I'm listening.")
            return
        
        # Check for quick commands
        if command in self.QUICK_COMMANDS:
            self._handle_quick_command(command)
        else:
            # Process through Groq API
            self._handle_llm_query(command)
    
    def _handle_quick_command(self, command: str):
        """Handle quick commands without LLM."""
        if command == "repeat":
            if self.last_response:
                self.speak(self.last_response)
            else:
                self.speak("Nothing to repeat.")
        
        elif command == "louder":
            self.volume = min(1.0, self.volume + 0.2)
            if self.tts_engine:
                self.tts_engine.setProperty('volume', self.volume)
            self.speak("Volume increased.")
        
        elif command == "quieter":
            self.volume = max(0.2, self.volume - 0.2)
            if self.tts_engine:
                self.tts_engine.setProperty('volume', self.volume)
            self.speak("Volume decreased.")
        
        elif command in ["where am i", "what's ahead"]:
            context = self.context_provider() if self.context_provider else {}
            response = self.groq_client.process_user_query(command, context)
            self.speak(response)
        
        else:
            response = self.QUICK_COMMANDS[command]
            if response:
                self.speak(response)
    
    def _handle_llm_query(self, query: str):
        """Handle query through Groq LLM."""
        context = self.context_provider() if self.context_provider else None
        response = self.groq_client.process_user_query(query, context)
        self.speak(response)
    
    def speak(self, text: str, priority: AudioPriority = AudioPriority.NORMAL):
        """Speak text through TTS."""
        self.last_response = text
        self.audio_engine.speak_immediate(text, "center", priority)
    
    def speak_alert(self, text: str, direction: str = "center"):
        """Speak an alert message with high priority."""
        self.audio_engine.play_alert(text, direction, AudioPriority.HIGH)
    
    def process_text_input(self, text: str) -> str:
        """Process text input and return response (for non-voice interfaces)."""
        context = self.context_provider() if self.context_provider else None
        response = self.groq_client.process_user_query(text, context)
        return response
    
    def get_pending_commands(self) -> list:
        """Get any pending voice commands."""
        commands = []
        while not self.command_queue.empty():
            try:
                commands.append(self.command_queue.get_nowait())
            except queue.Empty:
                break
        return commands


# Singleton instance
_voice_interface: Optional[VoiceInterface] = None

def get_voice_interface(context_provider: Optional[Callable] = None) -> VoiceInterface:
    """Get or create singleton voice interface."""
    global _voice_interface
    if _voice_interface is None:
        _voice_interface = VoiceInterface(context_provider)
    return _voice_interface
