"""
Haptic Feedback Controller
Provides vibration patterns for different hazard types and urgency levels
"""

import time
import threading
from typing import Optional, List, Callable
from dataclasses import dataclass
from enum import Enum
import queue

class HapticPattern(Enum):
    """Predefined vibration patterns for different scenarios."""
    # Static obstacles
    STATIC_FAR = "static_far"           # Single soft pulse
    STATIC_MEDIUM = "static_medium"     # Double pulse
    STATIC_CLOSE = "static_close"       # Triple pulse
    
    # Moving objects
    MOVING_SLOW = "moving_slow"         # Gradual increasing vibration
    MOVING_FAST = "moving_fast"         # Rapid pulsing
    MOVING_APPROACHING = "approaching"  # Accelerating pattern
    
    # Immediate danger
    DANGER_WARNING = "danger_warning"   # Strong continuous vibration
    DANGER_CRITICAL = "danger_critical" # Maximum intensity rapid pulse
    COLLISION_IMMINENT = "collision"    # Urgent SOS-like pattern
    
    # Navigation cues
    TURN_LEFT = "turn_left"             # Left-weighted pulses
    TURN_RIGHT = "turn_right"           # Right-weighted pulses
    STOP = "stop"                       # Solid continuous
    CLEAR_PATH = "clear"                # Single confirmation pulse

@dataclass
class VibrationCommand:
    """Represents a vibration command with intensity and duration."""
    intensity: float  # 0.0 to 1.0
    duration: float   # seconds
    pause: float = 0.0  # pause after vibration

@dataclass
class HapticEvent:
    """A haptic feedback event to be processed."""
    pattern: HapticPattern
    priority: int  # Higher = more important
    direction: str = "center"  # left, right, center
    distance: float = 1.0  # 0.0 (close) to 1.0 (far)

class HapticController:
    """
    Controls haptic/vibration feedback for the system.
    Supports multiple output backends (GPIO, serial, Bluetooth, etc.)
    """
    
    # Pattern definitions: list of (intensity, duration, pause) tuples
    PATTERNS = {
        HapticPattern.STATIC_FAR: [
            VibrationCommand(0.3, 0.1, 0.0)
        ],
        HapticPattern.STATIC_MEDIUM: [
            VibrationCommand(0.5, 0.1, 0.1),
            VibrationCommand(0.5, 0.1, 0.0)
        ],
        HapticPattern.STATIC_CLOSE: [
            VibrationCommand(0.7, 0.1, 0.1),
            VibrationCommand(0.7, 0.1, 0.1),
            VibrationCommand(0.7, 0.1, 0.0)
        ],
        HapticPattern.MOVING_SLOW: [
            VibrationCommand(0.3, 0.2, 0.3),
            VibrationCommand(0.5, 0.2, 0.2),
            VibrationCommand(0.7, 0.2, 0.0)
        ],
        HapticPattern.MOVING_FAST: [
            VibrationCommand(0.8, 0.05, 0.05),
            VibrationCommand(0.8, 0.05, 0.05),
            VibrationCommand(0.8, 0.05, 0.05),
            VibrationCommand(0.8, 0.05, 0.05),
            VibrationCommand(0.8, 0.05, 0.0)
        ],
        HapticPattern.MOVING_APPROACHING: [
            VibrationCommand(0.4, 0.15, 0.2),
            VibrationCommand(0.6, 0.12, 0.15),
            VibrationCommand(0.8, 0.1, 0.1),
            VibrationCommand(1.0, 0.1, 0.0)
        ],
        HapticPattern.DANGER_WARNING: [
            VibrationCommand(0.9, 0.5, 0.0)
        ],
        HapticPattern.DANGER_CRITICAL: [
            VibrationCommand(1.0, 0.1, 0.05),
            VibrationCommand(1.0, 0.1, 0.05),
            VibrationCommand(1.0, 0.1, 0.05),
            VibrationCommand(1.0, 0.1, 0.05),
            VibrationCommand(1.0, 0.1, 0.0)
        ],
        HapticPattern.COLLISION_IMMINENT: [
            VibrationCommand(1.0, 0.1, 0.05),
            VibrationCommand(1.0, 0.1, 0.05),
            VibrationCommand(1.0, 0.1, 0.15),
            VibrationCommand(1.0, 0.2, 0.05),
            VibrationCommand(1.0, 0.2, 0.05),
            VibrationCommand(1.0, 0.2, 0.0)
        ],
        HapticPattern.TURN_LEFT: [
            VibrationCommand(0.7, 0.15, 0.1),
            VibrationCommand(0.5, 0.1, 0.1),
            VibrationCommand(0.3, 0.05, 0.0)
        ],
        HapticPattern.TURN_RIGHT: [
            VibrationCommand(0.3, 0.05, 0.1),
            VibrationCommand(0.5, 0.1, 0.1),
            VibrationCommand(0.7, 0.15, 0.0)
        ],
        HapticPattern.STOP: [
            VibrationCommand(1.0, 0.8, 0.0)
        ],
        HapticPattern.CLEAR_PATH: [
            VibrationCommand(0.2, 0.1, 0.0)
        ]
    }
    
    def __init__(self, vibration_callback: Optional[Callable[[float], None]] = None):
        """
        Initialize haptic controller.
        
        Args:
            vibration_callback: Function to call with vibration intensity (0.0-1.0).
                               If None, uses simulated output.
        """
        self.vibration_callback = vibration_callback or self._simulated_vibration
        self.event_queue: queue.PriorityQueue = queue.PriorityQueue()
        self.is_running = False
        self.haptic_thread: Optional[threading.Thread] = None
        self.current_vibration = 0.0
        self.last_event_time: float = 0.0
        self.min_event_interval = 0.3  # Minimum time between events
        
    def _simulated_vibration(self, intensity: float):
        """Simulated vibration output for testing."""
        bars = int(intensity * 20)
        print(f"[HAPTIC] {'█' * bars}{'░' * (20-bars)} {intensity:.2f}")
    
    def start(self):
        """Start the haptic feedback processing thread."""
        if not self.is_running:
            self.is_running = True
            self.haptic_thread = threading.Thread(target=self._haptic_loop, daemon=True)
            self.haptic_thread.start()
    
    def stop(self):
        """Stop the haptic feedback processing thread."""
        self.is_running = False
        if self.haptic_thread:
            self.haptic_thread.join(timeout=1.0)
        self.vibration_callback(0.0)  # Ensure motor stops
    
    def _haptic_loop(self):
        """Main haptic processing loop."""
        while self.is_running:
            try:
                priority, event = self.event_queue.get(timeout=0.1)
                self._execute_pattern(event)
            except queue.Empty:
                continue
            except Exception as e:
                print(f"Haptic error: {e}")
    
    def _execute_pattern(self, event: HapticEvent):
        """Execute a haptic pattern."""
        pattern = self.PATTERNS.get(event.pattern, [])
        
        # Adjust intensity based on distance
        distance_multiplier = 1.0 - (event.distance * 0.5)  # Closer = stronger
        
        for command in pattern:
            if not self.is_running:
                break
            
            adjusted_intensity = min(1.0, command.intensity * distance_multiplier)
            self.current_vibration = adjusted_intensity
            self.vibration_callback(adjusted_intensity)
            
            time.sleep(command.duration)
            
            if command.pause > 0:
                self.vibration_callback(0.0)
                time.sleep(command.pause)
        
        self.current_vibration = 0.0
        self.vibration_callback(0.0)
    
    def trigger(self, pattern: HapticPattern, direction: str = "center", 
                distance: float = 0.5, priority: int = 1):
        """Trigger a haptic feedback pattern."""
        current_time = time.time()
        
        # Rate limiting
        if current_time - self.last_event_time < self.min_event_interval:
            if priority < 3:  # Only skip low-priority events
                return
        
        self.last_event_time = current_time
        event = HapticEvent(pattern, priority, direction, distance)
        
        # Negative priority for max-heap behavior
        self.event_queue.put((-priority, event))
    
    def trigger_from_danger_level(self, danger_level: int, is_moving: bool = False,
                                   direction: str = "center", distance: float = 0.5):
        """
        Trigger appropriate haptic pattern based on danger level.
        
        Args:
            danger_level: 0=clear, 1=low, 2=medium, 3=high, 4=critical
            is_moving: Whether the object is moving
            direction: Direction of the hazard
            distance: Estimated distance (0.0=close, 1.0=far)
        """
        pattern_map = {
            0: HapticPattern.CLEAR_PATH,
            1: HapticPattern.STATIC_FAR if not is_moving else HapticPattern.MOVING_SLOW,
            2: HapticPattern.STATIC_MEDIUM if not is_moving else HapticPattern.MOVING_FAST,
            3: HapticPattern.DANGER_WARNING if not is_moving else HapticPattern.MOVING_APPROACHING,
            4: HapticPattern.COLLISION_IMMINENT
        }
        
        pattern = pattern_map.get(danger_level, HapticPattern.STATIC_FAR)
        self.trigger(pattern, direction, distance, priority=danger_level)
    
    def stop_all(self):
        """Immediately stop all vibration."""
        # Clear queue
        while not self.event_queue.empty():
            try:
                self.event_queue.get_nowait()
            except queue.Empty:
                break
        
        self.current_vibration = 0.0
        self.vibration_callback(0.0)


# Singleton instance
_haptic_controller: Optional[HapticController] = None

def get_haptic_controller(callback: Optional[Callable[[float], None]] = None) -> HapticController:
    """Get or create singleton haptic controller."""
    global _haptic_controller
    if _haptic_controller is None:
        _haptic_controller = HapticController(callback)
        _haptic_controller.start()
    return _haptic_controller
