"""
Example Integration: Brain 2 with YOLO Detection Pipeline
Shows how to connect Brain 2 to your existing detection system
"""

import time
from brain2 import create_brain2_controller, DangerLevel

def main():
    # Create Brain 2 controller
    # Set vibration_callback to your hardware function if using real vibration motor
    brain2 = create_brain2_controller(
        enable_voice=True,
        enable_haptic=True,
        enable_audio=True,
        vibration_callback=None  # Replace with your hardware callback
    )
    
    # Set frame dimensions to match your camera
    brain2.set_frame_dimensions(640, 480)
    
    # Start the system
    brain2.start()
    
    try:
        # Simulate detection loop (replace with your actual YOLO pipeline)
        while True:
            # Example: Get detections from YOLO
            # In your actual code, replace this with real YOLO output
            mock_detections = [
                {
                    'label': 'car',
                    'bbox': (200, 300, 350, 400),  # x1, y1, x2, y2
                    'confidence': 0.92
                },
                {
                    'label': 'person',
                    'bbox': (400, 200, 480, 450),
                    'confidence': 0.87
                }
            ]
            
            # Send detections to Brain 2 for hazard analysis
            brain2.process_detections(mock_detections)
            
            # Example: Handle user text query
            # response = brain2.send_user_query("What's around me?")
            # print(f"Response: {response}")
            
            # Simulate frame rate
            time.sleep(0.033)  # ~30 FPS
            
    except KeyboardInterrupt:
        print("\nShutting down...")
    finally:
        brain2.stop()

if __name__ == "__main__":
    main()
