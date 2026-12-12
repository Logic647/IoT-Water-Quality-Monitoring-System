#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
MQTT 联调自检脚本（配合 docs/报文格式规范.md v1.0）

安装：pip install paho-mqtt
发布：python mqtt_smoke_test.py --host 1.2.3.4 --username water-sim --password 'xxx' --publish normal
订阅：python mqtt_smoke_test.py --host 1.2.3.4 --username water-app --password 'xxx' --subscribe

退出码：0 成功 / 1 参数或连接错误 / 2 超时未收到消息
"""
import argparse
import json
import sys
import time
import uuid
from datetime import datetime

try:
    import paho.mqtt.client as mqtt
except ImportError:
    sys.exit("缺少依赖：pip install paho-mqtt  （国内可用 -i https://mirrors.aliyun.com/pypi/simple）")

MQTT_V311 = getattr(mqtt, "MQTTv311", 4)
PAHO_V2 = hasattr(mqtt, "CallbackAPIVersion")


def now_str() -> str:
    return datetime.now().strftime("%Y-%m-%d %H:%M:%S")


def _rc(rest) -> int:
    """兼容 paho 1.x / 2.x 的 on_connect 回调。

    签名中 client/userdata/flags 已绑定，*rest 从 flags 之后开始：
      1.x: rest = (rc,)
      2.x: rest = (reason_code, properties)
    → 两者 rc/reason_code 都在 rest[0]。
    """
    val = rest[0] if rest else 0
    return int(getattr(val, "value", val))   # paho 2.x 传入 ReasonCode，取 .value


def build_payload(kind: str, station: str) -> dict:
    """按规范 §3 生成样例；kind: normal | exceed | illegal"""
    data = {
        "normal":   dict(ph=7.24, dissolvedOxygen=6.85, turbidity=12.5, ammoniaNitrogen=0.420, waterTemperature=18.3),
        "exceed":   dict(ph=9.35, dissolvedOxygen=3.10, turbidity=268.0, ammoniaNitrogen=2.860, waterTemperature=24.7),
        # illegal: pH 超物理量程 0–14，期望被解析器 E04 丢弃并记日志
        "illegal":  dict(ph=16.2, dissolvedOxygen=6.10, turbidity=18.0, ammoniaNitrogen=0.500, waterTemperature=19.0),
    }[kind]
    return {
        "msgId": str(uuid.uuid4()),
        "version": "1.0",
        "stationCode": station,
        "deviceCode": f"DEV-{station[3:]}-01",
        "collectTime": now_str(),
        "source": "SIM",
        "data": data,
    }


def make_client(args, on_connect, on_message=None, on_subscribe=None):
    kwargs = dict(client_id=args.client_id, protocol=MQTT_V311)
    if PAHO_V2:
        client = mqtt.Client(mqtt.CallbackAPIVersion.VERSION2, **kwargs)
    else:
        client = mqtt.Client(**kwargs)
    if args.username:
        client.username_pw_set(args.username, args.password)
    client.on_connect = on_connect
    if on_message:
        client.on_message = on_message
    if on_subscribe:
        client.on_subscribe = on_subscribe
    return client


def do_publish(args) -> int:
    topic = args.topic or f"water/{args.station}/quality"
    payload = json.dumps(build_payload(args.publish, args.station), ensure_ascii=False)
    # 生产发送不带缩进，模拟真实报文体积
    connected = {"ok": False, "rc": None}

    def on_connect(client, userdata, flags, *rest):
        rc = _rc(rest)
        connected["rc"] = rc
        connected["ok"] = rc == 0

    client = make_client(args, on_connect)
    print(f"连接 {args.host}:{args.port} 用户={args.username or '<匿名>'} ...")
    try:
        client.connect(args.host, args.port, keepalive=60)
    except Exception as e:
        print(f"[失败] 无法连接 Broker：{e}")
        return 1
    client.loop_start()
    for _ in range(50):
        if connected["rc"] is not None:
            break
        time.sleep(0.1)

    if not connected["ok"]:
        print(f"[失败] CONNACK 返回码 ={connected['rc']}（4/5=账号密码错误，135=未认证被拒）")
        client.loop_stop()
        return 1

    info = client.publish(topic, payload, qos=args.qos)
    info.wait_for_publish(timeout=5)
    ok = info.is_published()
    print(f"[{'成功' if ok else '失败'}] 已发布到 {topic}  qos={args.qos}  {len(payload.encode())} B")
    print("载荷：" + payload)
    client.loop_stop()
    client.disconnect()
    return 0 if ok else 1


def do_subscribe(args) -> int:
    topic = args.topic or "water/+/quality"
    stats = {"count": 0, "bad": 0, "denied": False}

    def on_connect(client, userdata, flags, *rest):
        rc = _rc(rest)
        if rc == 0:
            client.subscribe(topic, qos=args.qos)
            print(f"[已连接] 订阅 {topic}  qos={args.qos}，等待消息（Ctrl+C 退出）")
        else:
            print(f"[失败] CONNACK 返回码 ={rc}")

    def on_subscribe(client, userdata, mid, granted, *rest):
        """SUBACK：128 表示 Broker 的 ACL 拒绝该订阅"""
        codes = [getattr(g, "value", g) for g in granted]
        if any(int(c) == 128 for c in codes):
            stats["denied"] = True
            print(f"[被拒绝] SUBACK={codes}：账号无订阅 {topic} 的权限（检查 ACL）")
        else:
            print(f"[订阅成功] SUBACK={codes}")

    def on_message(client, userdata, msg):
        stats["count"] += 1
        raw = msg.payload.decode("utf-8", errors="replace")
        try:
            obj = json.loads(raw)
            station = obj.get("stationCode", "?")
            ct = obj.get("collectTime", "?")
            d = obj.get("data", {})
            summary = (f"pH={d.get('ph')} 溶解氧={d.get('dissolvedOxygen')} "
                       f"浊度={d.get('turbidity')} 氨氮={d.get('ammoniaNitrogen')} "
                       f"水温={d.get('waterTemperature')}")
            print(f"[{stats['count']:03d}] {msg.topic} | {station} | {ct} | {summary}")
        except json.JSONDecodeError:
            stats["bad"] += 1
            print(f"[{stats['count']:03d}] {msg.topic} | 非 JSON 载荷：{raw[:120]}")

    client = make_client(args, on_connect, on_message, on_subscribe)
    try:
        client.connect(args.host, args.port, keepalive=60)
    except Exception as e:
        print(f"[失败] 无法连接 Broker：{e}")
        return 1
    client.loop_start()
    try:
        deadline = time.time() + args.timeout
        while time.time() < deadline and (args.count == 0 or stats["count"] < args.count):
            time.sleep(0.2)
    except KeyboardInterrupt:
        print("\n收到中断，退出。")
    client.loop_stop()
    client.disconnect()

    print(f"\n共收到 {stats['count']} 条（非法载荷 {stats['bad']} 条）")
    if stats["denied"]:
        return 3
    if args.count and stats["count"] < args.count:
        print(f"[超时] 期望 {args.count} 条，实际 {stats['count']} 条")
        return 2
    return 0


def main() -> int:
    p = argparse.ArgumentParser(description="水质监测 MQTT 联调自检")
    p.add_argument("--host", required=True, help="EMQX 公网 IP 或域名")
    p.add_argument("--port", type=int, default=1883)
    p.add_argument("--username", default="", help="water-sim（发布）/ water-app（订阅）")
    p.add_argument("--password", default="")
    p.add_argument("--client-id", default=f"smoke-{uuid.uuid4().hex[:8]}")
    p.add_argument("--station", default="ST-RV-001", help="发布时使用的站点编号")
    p.add_argument("--topic", default="", help="默认发布 water/{station}/quality，订阅 water/+/quality")
    p.add_argument("--qos", type=int, default=1, choices=[0, 1, 2])
    mode = p.add_mutually_exclusive_group(required=True)
    mode.add_argument("--publish", choices=["normal", "exceed", "illegal"], help="发布一条样例报文")
    mode.add_argument("--subscribe", action="store_true", help="订阅并打印收到的报文")
    p.add_argument("--count", type=int, default=0, help="订阅模式：收到 N 条后退出，0=不限")
    p.add_argument("--timeout", type=int, default=60, help="订阅模式最长等待秒数")
    args = p.parse_args()

    if args.publish and not args.username:
        print("[提示] 未指定 --username，若 Broker 已启用认证将被拒绝（code 135）")
    return do_publish(args) if args.publish else do_subscribe(args)


if __name__ == "__main__":
    sys.exit(main())
