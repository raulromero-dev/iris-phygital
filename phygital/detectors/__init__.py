from dataclasses import dataclass


@dataclass
class Evidence:
    category: str  # camera | gps_tracker | ble_tracker | smart_glasses | heat_source
    text: str
    weight: float  # strength in [0,1]; combined by noisy-OR
    source: str
