"""
Real-Time Hazard Analyzer
Combines YOLO detections with LLM reasoning for intelligent risk assessment
"""

import time
from typing import Dict, List, Any, Optional, Tuple
from dataclasses import dataclass, field
from collections import deque
from enum import Enum
import numpy as np
from .groq_client import get_groq_client

class DangerLevel(Enum):
    CLEAR = 0
    LOW = 1
    MEDIUM = 2
    HIGH = 3
    CRITICAL = 4

@dataclass
class DetectedObject:
    """Represents a detected object with spatial and temporal data."""
    label: str
    confidence: float
    bbox: Tuple[int, int, int, int]  # x1, y1, x2, y2
    center: Tuple[float, float]
    distance: float  # estimated distance in meters
    position: str  # left, center, right
    timestamp: float = field(default_factory=time.time)
    velocity: Tuple[float, float] = (0.0, 0.0)  # movement vector

@dataclass
class HazardAlert:
    """Structured hazard alert with priority and spatial info."""
    message: str
    danger_level: DangerLevel
    direction: str  # left, right, center, behind
    distance: float
    object_type: str
    timestamp: float = field(default_factory=time.time)

class HazardAnalyzer:
    """
    Analyzes detected objects for potential hazards using LLM reasoning.
    Tracks object motion across frames for collision prediction.
    """
    
    # Dangerous object categories
    DANGER_OBJECTS = {
        'vehicle': ['car', 'truck', 'bus', 'motorcycle', 'bicycle'],
        'obstacle': ['wall', 'pole', 'tree', 'fire hydrant', 'parking meter'],
        'terrain': ['stairs', 'curb', 'hole', 'puddle'],
        'moving': ['person', 'dog', 'cat', 'bird']
    }
    
    # Distance thresholds in meters
    DISTANCE_THRESHOLDS = {
        DangerLevel.CRITICAL: 0.5,
        DangerLevel.HIGH: 1.5,
        DangerLevel.MEDIUM: 3.0,
        DangerLevel.LOW: 5.0
    }
    
    def __init__(self, frame_history_size: int = 10):
        self.groq_client = get_groq_client()
        self.object_history: Dict[str, deque] = {}  # Track objects across frames
        self.frame_history_size = frame_history_size
        self.last_alert_time: Dict[str, float] = {}
        self.alert_cooldown = 1.0  # seconds between repeated alerts
        
    def estimate_distance(self, bbox: Tuple[int, int, int, int], 
                          frame_height: int, object_type: str) -> float:
        """
        Estimate distance based on bounding box size and object type.
        Uses simple perspective geometry.
        """
        _, y1, _, y2 = bbox
        box_height = y2 - y1
        
        # Reference heights for different object types (in pixels at 1 meter)
        reference_heights = {
            'person': 400, 'car': 200, 'truck': 250, 'bus': 300,
            'bicycle': 300, 'motorcycle': 350, 'dog': 150,
            'default': 200
        }
        
        ref_height = reference_heights.get(object_type, reference_heights['default'])
        
        if box_height > 0:
            distance = (ref_height / box_height) * 1.5  # Calibration factor
            return max(0.3, min(distance, 10.0))  # Clamp between 0.3m and 10m
        return 5.0
    
    def calculate_position(self, center_x: float, frame_width: int) -> str:
        """Determine if object is left, center, or right."""
        relative_x = center_x / frame_width
        if relative_x < 0.35:
            return "left"
        elif relative_x > 0.65:
            return "right"
        return "center"
    
    def track_object_motion(self, obj_id: str, current_pos: Tuple[float, float]) -> Tuple[float, float]:
        """Track object motion across frames to calculate velocity."""
        if obj_id not in self.object_history:
            self.object_history[obj_id] = deque(maxlen=self.frame_history_size)
        
        history = self.object_history[obj_id]
        history.append((current_pos, time.time()))
        
        if len(history) >= 2:
            old_pos, old_time = history[0]
            new_pos, new_time = history[-1]
            dt = new_time - old_time
            if dt > 0:
                vx = (new_pos[0] - old_pos[0]) / dt
                vy = (new_pos[1] - old_pos[1]) / dt
                return (vx, vy)
        return (0.0, 0.0)
    
    def classify_danger_level(self, obj: DetectedObject) -> DangerLevel:
        """Classify danger level based on distance and object type."""
        # Check if object is in a dangerous category
        is_dangerous = any(
            obj.label.lower() in items 
            for items in self.DANGER_OBJECTS.values()
        )
        
        # Adjust thresholds for moving objects
        velocity_magnitude = np.sqrt(obj.velocity[0]**2 + obj.velocity[1]**2)
        distance_adjustment = velocity_magnitude * 0.5  # Reduce effective distance for fast objects
        effective_distance = obj.distance - distance_adjustment
        
        for level, threshold in self.DISTANCE_THRESHOLDS.items():
            if effective_distance <= threshold:
                return level
        
        return DangerLevel.CLEAR
    
    def process_detections(self, detections: List[Dict], 
                           frame_width: int, frame_height: int) -> List[HazardAlert]:
        """
        Process YOLO detections and generate hazard alerts.
        Uses both rule-based analysis and LLM reasoning.
        """
        current_time = time.time()
        detected_objects: List[DetectedObject] = []
        
        # Convert raw detections to DetectedObject instances
        for det in detections:
            bbox = det.get('bbox', (0, 0, 0, 0))
            label = det.get('label', 'unknown')
            confidence = det.get('confidence', 0.0)
            
            center_x = (bbox[0] + bbox[2]) / 2
            center_y = (bbox[1] + bbox[3]) / 2
            
            distance = self.estimate_distance(bbox, frame_height, label)
            position = self.calculate_position(center_x, frame_width)
            
            obj_id = f"{label}_{int(center_x)}_{int(center_y)}"
            velocity = self.track_object_motion(obj_id, (center_x, center_y))
            
            detected_objects.append(DetectedObject(
                label=label,
                confidence=confidence,
                bbox=bbox,
                center=(center_x, center_y),
                distance=distance,
                position=position,
                velocity=velocity
            ))
        
        # Generate alerts for dangerous objects
        alerts: List[HazardAlert] = []
        llm_context = self._build_llm_context(detected_objects)
        
        for obj in detected_objects:
            danger_level = self.classify_danger_level(obj)
            
            if danger_level.value >= DangerLevel.MEDIUM.value:
                # Check cooldown
                alert_key = f"{obj.label}_{obj.position}"
                if alert_key in self.last_alert_time:
                    if current_time - self.last_alert_time[alert_key] < self.alert_cooldown:
                        continue
                
                # Get LLM analysis for high-priority alerts
                if danger_level.value >= DangerLevel.HIGH.value:
                    message = self.groq_client.analyze_hazard(llm_context)
                else:
                    message = self._generate_quick_alert(obj, danger_level)
                
                alerts.append(HazardAlert(
                    message=message,
                    danger_level=danger_level,
                    direction=obj.position,
                    distance=obj.distance,
                    object_type=obj.label
                ))
                
                self.last_alert_time[alert_key] = current_time
        
        # Sort by danger level (highest first)
        alerts.sort(key=lambda x: x.danger_level.value, reverse=True)
        return alerts
    
    def _build_llm_context(self, objects: List[DetectedObject]) -> Dict[str, Any]:
        """Build context dictionary for LLM analysis."""
        return {
            'objects': [obj.label for obj in objects],
            'positions': [obj.position for obj in objects],
            'distances': [f"{obj.distance:.1f}m" for obj in objects],
            'movement_vectors': [
                f"{'approaching' if obj.velocity[1] > 0 else 'receding'}" 
                for obj in objects
            ],
            'user_direction': 'forward'
        }
    
    def _generate_quick_alert(self, obj: DetectedObject, danger_level: DangerLevel) -> str:
        """Generate quick rule-based alert without LLM call."""
        distance_word = "very close" if obj.distance < 1 else "ahead"
        return f"{obj.label.capitalize()} {obj.position}. {distance_word}."
