"""
Brain 2 Controller - Communication & Intelligence Layer
Main controller integrating Groq LLM, hazard analysis, spatial audio, and haptic feedback
"""

import time
import threading
from typing import Dict, List, Any, Optional, Callable
from dataclasses import dataclass, field
from queue import Queue
import asyncio

from .groq_client import get_groq_client, GroqClient
from .hazard_analyzer import HazardAnalyzer, HazardAlert, DangerLevel
from .spatial_audio import get_spatial_audio_engine, SpatialAudioEngine, AudioPriority
from .haptic_feedback import get_haptic_controller, HapticController, HapticPattern
from .voice_interface import get_voice_interface, VoiceInterface

@dataclass
class Brain2Config:
    """Configuration for Brain 2 system."""
    enable_voice: bool = True
    enable_haptic: bool = True
    enable_audio: bool = True
    alert_cooldown: float = 1.5  # seconds between similar alerts
    critical_alert_cooldown: float = 0.5
    max_alerts_per_second: int = 3
    frame_width: int = 640
    frame_height: int = 480

@dataclass
class SystemState:
    """Current state of the Brain 2 system."""
    is_running: bool = False
    last_alert_time: float = 0.0
    alerts_this_second: int = 0
    current_environment: Dict[str, Any] = field(default_factory=dict)
    detected_objects: List[Dict] = field(default_factory=list)

class Brain2Controller:
    """
    Main controller for Brain 2 - Communication & Intelligence Layer.
    
    Integrates:
    - Groq LLM for intelligent reasoning
    - Real-time hazard analysis
    - Spatial audio feedback
    - Haptic/vibration feedback
    - Two-way voice communication
    """
    
    def __init__(self, config: Optional[Brain2Config] = None,
                 vibration_callback: Optional[Callable[[float], None]] = None):
        """
        Initialize Brain 2 Controller.
        
        Args:
            config: Configuration options
            vibration_callback: Callback for haptic feedback (for hardware integration)
        """
        self.config = config or Brain2Config()
        self.state = SystemState()
        
        # Initialize components
        self.groq_client = get_groq_client()
        self.hazard_analyzer = HazardAnalyzer()
        
        if self.config.enable_audio:
            self.audio_engine = get_spatial_audio_engine()
        else:
            self.audio_engine = None
        
        if self.config.enable_haptic:
            self.haptic_controller = get_haptic_controller(vibration_callback)
        else:
            self.haptic_controller = None
        
        if self.config.enable_voice:
            self.voice_interface = get_voice_interface(self._get_current_context)
        else:
            self.voice_interface = None
        
        # Processing queue and thread
        self.detection_queue: Queue = Queue(maxsize=10)
        self.processing_thread: Optional[threading.Thread] = None
        
    def start(self):
        """Start the Brain 2 system."""
        if self.state.is_running:
            return
        
        self.state.is_running = True
        
        # Start processing thread
        self.processing_thread = threading.Thread(target=self._processing_loop, daemon=True)
        self.processing_thread.start()
        
        # Start voice listening
        if self.voice_interface:
            self.voice_interface.start_listening()
        
        # Announce system ready
        if self.audio_engine:
            self.audio_engine.speak_immediate("IRIS ready.", "center", AudioPriority.NORMAL)
        
        print("[Brain2] System started")
    
    def stop(self):
        """Stop the Brain 2 system."""
        self.state.is_running = False
        
        if self.voice_interface:
            self.voice_interface.stop_listening()
        
        if self.haptic_controller:
            self.haptic_controller.stop_all()
        
        if self.processing_thread:
            self.processing_thread.join(timeout=2.0)
        
        print("[Brain2] System stopped")
    
    def process_detections(self, detections: List[Dict]):
        """
        Process YOLO detections from Brain 1.
        
        Args:
            detections: List of detection dicts with 'label', 'bbox', 'confidence'
        """
        # Don't block - use queue
        if not self.detection_queue.full():
            self.detection_queue.put(detections)
        
        # Also update state for context queries
        self.state.detected_objects = detections
    
    def _processing_loop(self):
        """Main processing loop for handling detections."""
        while self.state.is_running:
            try:
                # Get detections with timeout
                detections = self.detection_queue.get(timeout=0.1)
                self._process_frame_detections(detections)
            except Exception:
                continue
    
    def _process_frame_detections(self, detections: List[Dict]):
        """Process detections from a single frame."""
        current_time = time.time()
        
        # Reset alerts counter each second
        if current_time - self.state.last_alert_time > 1.0:
            self.state.alerts_this_second = 0
        
        # Get hazard alerts
        alerts = self.hazard_analyzer.process_detections(
            detections,
            self.config.frame_width,
            self.config.frame_height
        )
        
        # Process alerts (limited rate)
        for alert in alerts:
            if self.state.alerts_this_second >= self.config.max_alerts_per_second:
                break
            
            self._deliver_alert(alert)
            self.state.alerts_this_second += 1
            self.state.last_alert_time = current_time
    
    def _deliver_alert(self, alert: HazardAlert):
        """Deliver alert through audio and haptic channels."""
        # Determine audio priority
        audio_priority = {
            DangerLevel.CLEAR: AudioPriority.LOW,
            DangerLevel.LOW: AudioPriority.LOW,
            DangerLevel.MEDIUM: AudioPriority.NORMAL,
            DangerLevel.HIGH: AudioPriority.HIGH,
            DangerLevel.CRITICAL: AudioPriority.CRITICAL
        }.get(alert.danger_level, AudioPriority.NORMAL)
        
        # Audio feedback
        if self.audio_engine and alert.danger_level.value >= DangerLevel.MEDIUM.value:
            if alert.danger_level == DangerLevel.CRITICAL:
                self.audio_engine.play_alert(alert.message, alert.direction, audio_priority)
            else:
                self.audio_engine.speak_immediate(alert.message, alert.direction, audio_priority)
        
        # Haptic feedback
        if self.haptic_controller:
            # Determine if object is moving (based on label)
            is_moving = alert.object_type.lower() in [
                'car', 'truck', 'bus', 'motorcycle', 'bicycle', 'person', 'dog'
            ]
            
            self.haptic_controller.trigger_from_danger_level(
                danger_level=alert.danger_level.value,
                is_moving=is_moving,
                direction=alert.direction,
                distance=min(1.0, alert.distance / 5.0)  # Normalize to 0-1
            )
    
    def _get_current_context(self) -> Dict[str, Any]:
        """Get current environmental context for voice queries."""
        objects = self.state.detected_objects
        
        if not objects:
            return {"description": "No objects currently detected."}
        
        object_summary = {}
        for det in objects:
            label = det.get('label', 'unknown')
            object_summary[label] = object_summary.get(label, 0) + 1
        
        return {
            "objects_detected": object_summary,
            "total_objects": len(objects),
            "description": f"Currently detecting: {', '.join(f'{v} {k}' for k, v in object_summary.items())}"
        }
    
    def send_user_query(self, query: str) -> str:
        """
        Process a user text query.
        
        Args:
            query: User's question or command
            
        Returns:
            Response from Groq LLM
        """
        context = self._get_current_context()
        return self.groq_client.process_user_query(query, context)
    
    async def send_user_query_async(self, query: str) -> str:
        """Async version of user query processing."""
        context = self._get_current_context()
        return await self.groq_client.process_user_query_async(query, context)
    
    def trigger_immediate_alert(self, message: str, direction: str = "center",
                                 danger_level: DangerLevel = DangerLevel.HIGH):
        """Trigger an immediate alert (bypass normal processing)."""
        alert = HazardAlert(
            message=message,
            danger_level=danger_level,
            direction=direction,
            distance=0.5,
            object_type="alert"
        )
        self._deliver_alert(alert)
    
    def set_frame_dimensions(self, width: int, height: int):
        """Update frame dimensions for accurate position calculation."""
        self.config.frame_width = width
        self.config.frame_height = height


# Factory function for easy initialization
def create_brain2_controller(
    enable_voice: bool = True,
    enable_haptic: bool = True,
    enable_audio: bool = True,
    vibration_callback: Optional[Callable[[float], None]] = None
) -> Brain2Controller:
    """
    Create and configure a Brain 2 Controller.
    
    Args:
        enable_voice: Enable voice interaction
        enable_haptic: Enable haptic feedback
        enable_audio: Enable spatial audio
        vibration_callback: Hardware callback for vibration motor
        
    Returns:
        Configured Brain2Controller instance
    """
    config = Brain2Config(
        enable_voice=enable_voice,
        enable_haptic=enable_haptic,
        enable_audio=enable_audio
    )
    
    controller = Brain2Controller(config, vibration_callback)
    return controller
