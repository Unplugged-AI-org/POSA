"""Drive only a disposable POSA_Day16_* emulator via Android's UI hierarchy."""
import re
import subprocess
import xml.etree.ElementTree as ET

APP = "ai.unplugged.posa.debug"


def require(condition, message):
    if not condition:
        raise RuntimeError(message)


def bounds(node):
    return tuple(map(int, re.findall(r"-?\d+", node["bounds"])))


class UI:
    require = staticmethod(require)

    def __init__(self, serial, output):
        require(re.fullmatch(r"emulator-\d+", serial), "Specify an emulator serial")
        self.serial = serial
        self.output = output
        self.screen = None
        self.taps = []
        self.avd = self.adb("emu", "avd", "name").splitlines()[0]
        # Android 11 Google APIs images expose ro.kernel.qemu instead of ro.boot.qemu.
        require(self.avd.startswith("POSA_Day16_") and
                any(self.shell("getprop " + key) == "1" for key in ("ro.boot.qemu", "ro.kernel.qemu")),
                "Use a new disposable POSA_Day16_ emulator")
        self.dpi = int(self.shell("wm density").split()[-1])
        self.width, self.height = map(int, self.shell("wm size").split()[-1].split("x"))

    def adb(self, *args, binary=False):
        data = subprocess.check_output(["adb", "-s", self.serial, *args], timeout=120)
        return data if binary else data.decode().strip()

    def shell(self, command):
        return self.adb("shell", command)

    def offline(self):
        evidence = self.shell(
            "settings get global airplane_mode_on; cmd wifi status | head -1; "
            "dumpsys connectivity | grep 'Active default network:'; "
            "dumpsys telephony.registry | grep mDataConnectionState= || true")
        require(evidence.startswith("1\nWifi is disabled\n") and
                "Active default network: none" in evidence and
                set(re.findall(r"mDataConnectionState=(-?\d+)", evidence)) <= {"-1", "0"},
                f"Expected no connectivity, saw {evidence}")
        return evidence.splitlines()

    def launch(self):
        self.screen = None
        state = self.shell(f"am start -W -n {APP}/ai.unplugged.posa.MainActivity")
        print(state, flush=True)
        require("Status: ok" in state and "LaunchState: COLD" in state, state)
        return int(re.search(r"TotalTime: (\d+)", state)[1])

    def restart(self):
        self.shell(f"am force-stop {APP}")
        self.offline()
        ms = self.launch()
        self.find("example")
        return ms

    def nodes(self):
        if self.screen is None:
            for _ in range(4):
                data = self.shell('f=$(mktemp /data/local/tmp/posa16.XXXXXX) || exit 1; '
                                  'trap \'unlink "$f"\' EXIT; uiautomator dump "$f" >/dev/null; cat "$f"')
                if "<hierarchy" in data:
                    tree = ET.fromstring(data[data.index("<hierarchy"):])
                    nodes = [n.attrib for n in tree.iter("node") if n.get("package") == APP]
                    if nodes:
                        self.screen = nodes
                        break
            require(self.screen, "Missing POSA UI")
        return self.screen

    def capture(self, label):
        self.nodes()
        require(APP + "/" in self.shell("dumpsys window | grep mCurrentFocus | head -1"),
                "Refusing to capture a different app")
        shot = self.output / (label + ".png")
        shot.write_bytes(self.adb("exec-out", "screencap", "-p", binary=True))
        print(label, flush=True)
        return shot

    def visible(self, key):
        for n in self.nodes():
            if n["resource-id"] == APP + ":id/" + key or key.casefold() in (
                    n["text"].casefold(), n["content-desc"].casefold()):
                return n

    def has(self, key):
        self.screen = None
        return self.visible(key) is not None

    def swipe(self, down=True):
        x = self.width // 2
        start, end = int(self.height * .78), int(self.height * .31)
        if not down:
            start, end = end, start
        self.shell(f"input swipe {x} {start} {x} {end} 450")
        self.screen = None

    def find(self, key):
        for down in (True, False):
            for _ in range(4):
                n = self.visible(key)
                if n:
                    return n
                previous = self.nodes()
                self.swipe(down)
                if self.nodes() == previous:
                    break
        raise RuntimeError(f"Missing {key!r}: {[n['text'][:50] for n in self.nodes() if n['text']]}")

    def tap(self, key):
        n = self.find(key)
        require(n["enabled"] == "true", f"Disabled {key}")
        l, t, r, b = bounds(n)
        self.taps.append({"control": key, "bounds_px": [l, t, r, b]})
        print("tap", key, n["bounds"], flush=True)
        self.shell(f"input tap {(l+r)//2} {(t+b)//2}")
        self.screen = None

    def fill(self, hint, value):
        require(re.fullmatch(r"[a-zA-Z ]+", value), "Use simple sample names")
        fields = [n for n in self.nodes() if n["class"] == "android.widget.EditText"]
        require(len(fields) == 1 and fields[0]["text"] in ("", hint), f"Expected blank {hint}")
        l, t, r, b = bounds(fields[0])
        self.shell(f"input tap {(l+r)//2} {(t+b)//2}; input text {value.replace(' ', '%s')}")
        if "mInputShown=true" in self.shell("dumpsys input_method"):
            self.shell("input keyevent BACK")
        self.screen = None
        self.find(value)
