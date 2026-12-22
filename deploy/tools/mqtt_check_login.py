#!/usr/bin/env python3
"""验证一个 MQTT 账号密码能否通过 EMQX 认证（退出码 0 = CONNACK 0）。

密码从文件读取，避免出现在命令行/进程列表。用法:
  python mqtt_check_login.py <host> <port> <username> <password_file>
"""
import os
import sys
import time

try:
    import paho.mqtt.client as mqtt
except Exception as exc:  # paho 不在时给出明确失败
    print(f"paho-mqtt 不可用: {exc}", file=sys.stderr)
    sys.exit(3)


def main():
    if len(sys.argv) != 5:
        print("usage: mqtt_check_login.py <host> <port> <username> <password_file>",
              file=sys.stderr)
        sys.exit(2)
    host = sys.argv[1]
    port = int(sys.argv[2])
    username = sys.argv[3]
    password = open(sys.argv[4], encoding="utf-8").read().rstrip("\r\n")

    state = {"rc": None}

    def on_connect(client, userdata, flags, reason_code, properties=None):
        try:
            state["rc"] = int(reason_code.value)
        except Exception:
            state["rc"] = int(reason_code)
        try:
            client.disconnect()
        except Exception:
            pass

    client = mqtt.Client(mqtt.CallbackAPIVersion.VERSION2,
                         client_id=f"cred-check-{username}-{os.getpid()}",
                         clean_session=True)
    client.username_pw_set(username, password)
    client.on_connect = on_connect
    try:
        client.connect(host, port, 8)
        client.loop_start()
        deadline = time.time() + 8
        while state["rc"] is None and time.time() < deadline:
            time.sleep(0.05)
        client.loop_stop()
    except Exception as exc:
        print(f"connect failed: {type(exc).__name__}", file=sys.stderr)
        sys.exit(2)
    if state["rc"] == 0:
        print("auth ok")
        sys.exit(0)
    print(f"auth failed: CONNACK {state['rc']}", file=sys.stderr)
    sys.exit(1)


if __name__ == "__main__":
    main()
