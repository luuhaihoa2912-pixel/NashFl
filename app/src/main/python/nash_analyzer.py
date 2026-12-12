import json
import statistics


def analyze_device_headroom(payload_json: str) -> str:
    """
    Intelligent thermal, memory, GPU fill-rate, and Game Driver governor executed via Chaquopy.
    Strictly targets per-package rendering without touching global display resolution or DPI.
    """
    data = json.loads(payload_json)
    device_id = data.get("deviceId", "generic")
    cpu_load = float(data.get("cpuLoadPercent", 25.0))
    ram_total = max(1.0, float(data.get("totalRamMb", 4096.0)))
    ram_avail = max(0.0, float(data.get("availableRamMb", 1500.0)))
    swap_used = max(0.0, float(data.get("swapUsedMb", 0.0)))
    swap_total = max(1.0, float(data.get("swapTotalMb", 1.0)))
    temp_c = float(data.get("effectiveTempC", 34.0))
    downscale = max(0.35, min(1.0, float(data.get("downscaleFactor", 0.70))))
    native_w = int(data.get("screenWidth", 720))
    native_h = int(data.get("screenHeight", 1612))

    # 1. Thermal headroom (0-100) calibrated per SoC process node
    if device_id == "vivo_y17s":
        # 12nm Helio G85 throttles noticeably earlier (~41C battery / ~42.5C)
        comfort_floor, throttle_ceil = 33.0, 42.0
    elif device_id == "vivo_y36_4g":
        # 6nm Snapdragon 680 runs cool, bottleneck is FHD+ GPU fill-rate
        comfort_floor, throttle_ceil = 34.0, 43.5
    elif device_id == "vivo_y36_5g":
        # 7nm Dimensity 6020
        comfort_floor, throttle_ceil = 34.0, 43.5
    else:
        comfort_floor, throttle_ceil = 34.0, 43.0

    thermal_ratio = (temp_c - comfort_floor) / max(1.0, (throttle_ceil - comfort_floor))
    thermal_score = max(0.0, min(100.0, (1.0 - thermal_ratio) * 100.0))

    # 2. Memory pressure index (lower free RAM + high zRAM swap => jitter on rotation)
    free_ram_ratio = ram_avail / ram_total
    swap_pressure = min(1.0, swap_used / swap_total) if swap_total > 1.0 else 0.0
    mem_score = max(0.0, min(100.0, (free_ram_ratio * 130.0) - (swap_pressure * 30.0)))

    # 3. GPU pixel workload savings inside game backbuffer
    gpu_savings_pct = round((1.0 - (downscale * downscale)) * 100.0, 1)
    scaled_w = max(240, int(round(native_w * downscale / 2.0) * 2))
    scaled_h = max(480, int(round(native_h * downscale / 2.0) * 2))

    # 4. Overall smart readiness score (weighted: thermal 45%, memory 35%, CPU headroom 20%)
    cpu_headroom = max(0.0, min(100.0, 100.0 - cpu_load))
    headroom_score = int(round((thermal_score * 0.45) + (mem_score * 0.35) + (cpu_headroom * 0.20)))

    # 5. Smart policy decisions (per-package blur & driver, zero blind CPU pinning)
    allow_mild_thermal_relax = temp_c < (throttle_ceil - 3.0)
    recommend_pixel_blur = downscale <= 0.55
    recommend_trim_ram = free_ram_ratio < 0.38 or device_id == "vivo_y17s"
    recommend_game_driver = temp_c < (throttle_ceil - 1.2)
    driver_policy_code = "UPDATABLE_GAME_DRIVER" if recommend_game_driver else "THERMAL_SYSTEM_DRIVER"

    if temp_c >= throttle_ceil:
        strategy_code = "THERMAL_COOLDOWN"
        recommended_downscale = 0.45 if native_w >= 1000 else 0.55
        recommended_fps = 60
    elif device_id == "vivo_y36_4g":
        strategy_code = "ADRENO_FILLRATE_RELIEF"
        recommended_downscale = 0.65
        recommended_fps = 60
    elif device_id == "vivo_y36_5g":
        strategy_code = "DIMENSITY_STABLE_PACING"
        recommended_downscale = 0.75
        recommended_fps = 90 if temp_c < 38.5 else 60
    elif device_id == "vivo_y17s":
        strategy_code = "HELIO_G85_MEMORY_THERMAL_GUARD"
        recommended_downscale = 0.65
        recommended_fps = 60
    else:
        strategy_code = "ADAPTIVE_BALANCED"
        recommended_downscale = 0.75
        recommended_fps = 60

    return json.dumps({
        "engine": "python_chaquopy",
        "headroomScore": headroom_score,
        "thermalScore": int(round(thermal_score)),
        "memoryScore": int(round(mem_score)),
        "gpuFillSavingsPercent": gpu_savings_pct,
        "effectiveRenderSize": f"{scaled_w}x{scaled_h}",
        "allowMildThermalRelax": allow_mild_thermal_relax,
        "recommendPixelBlur": recommend_pixel_blur,
        "recommendTrimRam": recommend_trim_ram,
        "recommendGameDriver": recommend_game_driver,
        "driverPolicyCode": driver_policy_code,
        "strategyCode": strategy_code,
        "recommendedDownscale": recommended_downscale,
        "recommendedFps": recommended_fps
    })


def evaluate_thermal_safety(temp_c: float, threshold_c: float, history_json: str) -> str:
    """
    Evaluates thermal trend using statistics to detect rapid heat buildup
    before severe Funtouch OS throttling occurs.
    """
    try:
        samples = [float(x) for x in json.loads(history_json)]
    except Exception:
        samples = [float(temp_c)]

    if not samples:
        samples = [float(temp_c)]

    avg_temp = statistics.mean(samples)
    slope = (samples[-1] - samples[0]) / max(1, len(samples) - 1) if len(samples) >= 3 else 0.0
    should_restore = (temp_c >= threshold_c) or (temp_c >= (threshold_c - 0.8) and slope >= 0.35)

    return json.dumps({
        "shouldRestore": bool(should_restore),
        "avgTemp": round(avg_temp, 2),
        "heatSlope": round(slope, 3)
    })
