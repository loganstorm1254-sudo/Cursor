const ROBOT_TTL = 60 * 60;
const SESSION_TTL = 60 * 60 * 2;

const SETTING_KEYS = [
  "clock_24_hour",
  "eye_color",
  "custom_hue",
  "custom_saturation",
  "custom_enabled",
  "default_location",
  "dist_is_metric",
  "locale",
  "master_volume",
  "temp_is_fahrenheit",
  "time_zone",
  "button_wakeword",
  "data_collection",
  "app_locale",
  "kickstarter_eyes",
];

function parseLines(text) {
  const out = {};
  for (const line of String(text || "").split(/\r?\n/)) {
    const i = line.indexOf("=");
    if (i < 1) continue;
    out[line.slice(0, i)] = line.slice(i + 1);
  }
  return out;
}

function lines(obj) {
  return Object.entries(obj)
    .map(([k, v]) => `${k}=${v ?? ""}`)
    .join("\n") + "\n";
}

function settingsFrom(robot) {
  const settings = {};
  for (const key of SETTING_KEYS) settings[key] = robot[key] ?? "";
  return settings;
}

function settingsMatch(robot, settings) {
  for (const [key, value] of Object.entries(settings || {})) {
    const current = robot[key] ?? "";
    if (key === "custom_hue" || key === "custom_saturation") {
      if (Math.abs(Number(current) - Number(value)) > 0.02) return false;
    } else if (String(current) !== String(value)) {
      return false;
    }
  }
  return true;
}

function json(data, status = 200, headers = {}) {
  return new Response(JSON.stringify(data), {
    status,
    headers: { "content-type": "application/json", "cache-control": "no-store", ...headers },
  });
}

function clearSessionCookie(url) {
  const secure = url.protocol === "https:" ? "; Secure" : "";
  return `vector_session=; Path=/; HttpOnly${secure}; SameSite=Lax; Max-Age=0`;
}

function cookie(request, name) {
  const raw = request.headers.get("cookie") || "";
  const match = raw.match(new RegExp(`(?:^|; )${name}=([^;]*)`));
  return match ? decodeURIComponent(match[1]) : "";
}

async function readRobot(env, device) {
  const raw = await env.PANEL.get(`robot:${device}`);
  return raw ? JSON.parse(raw) : null;
}

async function writeRobot(env, robot) {
  await env.PANEL.put(`robot:${robot.device}`, JSON.stringify(robot), { expirationTtl: ROBOT_TTL });
  await env.PANEL.put("robots", JSON.stringify(await listDevices(env, robot.device)), { expirationTtl: ROBOT_TTL });
}

async function listDevices(env, extra) {
  const raw = await env.PANEL.get("robots");
  const devices = raw ? JSON.parse(raw) : [];
  if (extra && !devices.includes(extra)) devices.push(extra);
  return devices;
}

async function robotSync(request, env) {
  const body = parseLines(await request.text());
  const device = (body.device || "").trim();
  if (!device) return new Response("missing device\n", { status: 400 });

  const prev = (await readRobot(env, device)) || { device };
  const robot = {
    ...prev,
    device,
    pin: body.pin || prev.pin || "",
    pin_shown: body.pin_shown === "1" || Boolean(body.pin),
    menu: body.menu === "1",
    screen: body.screen || "",
    unlocked: body.unlocked === "1",
    session: body.session || "",
    accepted_code: body.accepted_code || "",
    updated: Date.now(),
  };
  for (const key of SETTING_KEYS) {
    if (body[key] !== undefined) robot[key] = body[key];
  }

  const pending = await env.PANEL.get("pending-unlock");
  let unlockCode = "";
  if (pending && (robot.pin_shown || robot.pin)) {
    unlockCode = pending;
  }

  if (robot.unlocked && robot.session && pending && robot.accepted_code === pending) {
    const ticket = await env.PANEL.get(`ticket:${pending}`);
    if (ticket) {
      await env.PANEL.put(`session:${robot.session}`, JSON.stringify({ device, session: robot.session }), {
        expirationTtl: SESSION_TTL,
      });
      await env.PANEL.put(`ticket-done:${ticket}`, robot.session, { expirationTtl: 120 });
      await env.PANEL.delete("pending-unlock");
      await env.PANEL.delete(`ticket:${pending}`);
    }
  }

  await writeRobot(env, robot);

  const reply = { unlock_code: unlockCode, command_id: "" };
  if (robot.unlocked && robot.pendingCommand) {
    if (settingsMatch(robot, robot.pendingCommand.settings)) {
      robot.pendingCommand = null;
      await writeRobot(env, robot);
    } else {
      reply.command_id = robot.pendingCommand.id;
      for (const [key, value] of Object.entries(robot.pendingCommand.settings || {})) {
        reply[`set.${key}`] = value;
      }
    }
  }
  return new Response(lines(reply), { headers: { "content-type": "text/plain" } });
}

async function beginUnlock(request, env) {
  const payload = await request.json();
  const code = String(payload.code || "").replace(/\D/g, "");
  if (code.length < 4 || code.length > 8) return json({ ok: false, error: "Enter the PIN shown on Vector." }, 400);

  const devices = await listDevices(env);
  let ready = false;
  let checkedIn = false;
  for (const device of devices) {
    const robot = await readRobot(env, device);
    if (!robot || Date.now() - robot.updated > 120000) continue;
    checkedIn = true;
    if (robot.pin_shown || robot.pin) ready = true;
  }
  if (!ready) {
    return json({
      ok: false,
      error: checkedIn
        ? "Vector checked in, but the face PIN has not reached the site yet. Keep the PIN on the face and click Connect again."
        : "Vector has not checked in to this site yet. Leave him on the charger with the PIN showing, then click Connect again.",
    }, 409);
  }

  const ticket = crypto.randomUUID();
  await env.PANEL.put("pending-unlock", code, { expirationTtl: 60 });
  await env.PANEL.put(`ticket:${code}`, ticket, { expirationTtl: 60 });
  return json({ ok: true, ticket });
}

async function waitUnlock(url, env) {
  const ticket = url.searchParams.get("ticket") || "";
  const session = await env.PANEL.get(`ticket-done:${ticket}`);
  if (!session) return json({ ok: false, waiting: true });
  const secure = url.protocol === "https:" ? "; Secure" : "";
  return json({ ok: true, session }, 200, {
    "set-cookie": `vector_session=${session}; Path=/; HttpOnly${secure}; SameSite=Lax; Max-Age=${SESSION_TTL}`,
  });
}

async function lockPanel(request, env) {
  const url = new URL(request.url);
  const session = cookie(request, "vector_session");
  if (session) await env.PANEL.delete(`session:${session}`);
  return json({ ok: true }, 200, { "set-cookie": clearSessionCookie(url) });
}

async function sessionRobot(request, env) {
  const session = cookie(request, "vector_session");
  if (!session) return null;
  const raw = await env.PANEL.get(`session:${session}`);
  if (!raw) return null;
  const info = JSON.parse(raw);
  const robot = await readRobot(env, info.device);
  if (!robot || robot.session !== session || !robot.unlocked) return null;
  return robot;
}

const FRAME_BYTES = 8 + 184 * 96 * 2;

async function robotFrame(request, env) {
  const url = new URL(request.url);
  const device = (url.searchParams.get("device") || "").trim();
  if (!device) return new Response("missing device\n", { status: 400 });
  const robot = await readRobot(env, device);
  if (!robot || Date.now() - robot.updated > 180000) {
    return new Response("unknown device\n", { status: 403 });
  }
  const bytes = new Uint8Array(await request.arrayBuffer());
  if (bytes.byteLength !== FRAME_BYTES) return new Response("bad frame\n", { status: 400 });
  const magic = String.fromCharCode(bytes[0], bytes[1], bytes[2], bytes[3]);
  const width = bytes[4] | (bytes[5] << 8);
  const height = bytes[6] | (bytes[7] << 8);
  if (magic !== "VFCE" || width !== 184 || height !== 96) {
    return new Response("bad frame\n", { status: 400 });
  }
  await env.PANEL.put(`frame:${device}`, bytes, { expirationTtl: ROBOT_TTL });
  return new Response("ok\n", { headers: { "content-type": "text/plain" } });
}

async function getFrame(request, env) {
  const robot = await sessionRobot(request, env);
  if (!robot) return new Response("locked\n", { status: 401 });
  const frame = await env.PANEL.get(`frame:${robot.device}`, { type: "arrayBuffer" });
  if (!frame) return new Response("no frame\n", { status: 404 });
  return new Response(frame, {
    headers: {
      "content-type": "application/octet-stream",
      "cache-control": "no-store",
    },
  });
}

async function getPanel(request, env) {
  const robot = await sessionRobot(request, env);
  if (!robot) return json({ ok: false, error: "locked" }, 401);
  return json({
    ok: true,
    device: robot.device,
    screen: robot.screen,
    menu: robot.menu,
    pending: Boolean(robot.pendingCommand),
    settings: settingsFrom(robot),
  });
}

async function saveSettings(request, env) {
  const robot = await sessionRobot(request, env);
  if (!robot) return json({ ok: false, error: "locked" }, 401);
  const payload = await request.json();
  const settings = {};
  for (const key of SETTING_KEYS) {
    if (payload[key] !== undefined) settings[key] = String(payload[key]);
  }
  robot.pendingCommand = { id: crypto.randomUUID(), settings };
  await writeRobot(env, robot);
  return json({ ok: true, queued: true });
}

export default {
  async fetch(request, env) {
    const url = new URL(request.url);
    if (url.pathname === "/api/robot/sync" && request.method === "POST") return robotSync(request, env);
    if (url.pathname === "/api/robot/frame" && request.method === "POST") return robotFrame(request, env);
    if (url.pathname === "/api/frame" && request.method === "GET") return getFrame(request, env);
    if (url.pathname === "/api/unlock" && request.method === "POST") return beginUnlock(request, env);
    if (url.pathname === "/api/unlock/wait" && request.method === "GET") return waitUnlock(url, env);
    if (url.pathname === "/api/lock" && request.method === "POST") return lockPanel(request, env);
    if (url.pathname === "/api/panel" && request.method === "GET") return getPanel(request, env);
    if (url.pathname === "/api/settings" && request.method === "POST") return saveSettings(request, env);
    if (url.pathname.startsWith("/api/")) return json({ ok: false, error: "not found" }, 404);
    return env.ASSETS.fetch(request);
  },
};
