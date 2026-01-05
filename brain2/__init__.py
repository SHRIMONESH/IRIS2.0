"""
Brain 2 - Communication & Intelligence Layer
Groq LLM-powered real-time hazard analysis and accessibility system
"""

from .groq_client import GroqClient, get_groq_client
from .hazard_analyzer import HazardAnalyzer, HazardAlert, DangerLevel, DetectedObject
from .spatial_audio import SpatialAudioEngine, get_spatial_audio_engine, AudioPriority, SpatialAudioCue
from .haptic_feedback import HapticController, get_haptic_controller, HapticPattern
from .voice_interface import VoiceInterface, get_voice_interface
from .brain2_controller import Brain2Controller, Brain2Config, create_brain2_controller

__all__ = [
    # Groq Client
    'GroqClient',
    'get_groq_client',
    
    # Hazard Analysis
    'HazardAnalyzer',
    'HazardAlert',
    'DangerLevel',
    'DetectedObject',
    
    # Spatial Audio
    'SpatialAudioEngine',
    'get_spatial_audio_engine',
    'AudioPriority',
    'SpatialAudioCue',
    
    # Haptic Feedback
    'HapticController',
    'get_haptic_controller',
    'HapticPattern',
    
    # Voice Interface
    'VoiceInterface',
    'get_voice_interface',
    
    # Main Controller
    'Brain2Controller',
    'Brain2Config',
    'create_brain2_controller',
]

__version__ = '2.0.0'
