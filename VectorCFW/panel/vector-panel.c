// QuietOS cloud panel agent.
// Polls the Cloudflare site and applies every robot setting after the
// typed face PIN is accepted. The arm-lift menu is not required.
#define _GNU_SOURCE
#include <curl/curl.h>
#include <ctype.h>
#include <errno.h>
#include <fcntl.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/stat.h>
#include <unistd.h>

#define FRAME_PATH "/run/vector-panel/face"
#define STATE_PATH "/run/vector-panel/state"
#define URL_PATH "/anki/etc/vector-panel.url"
#define CA_PATH "/anki/etc/vector-panel-ca.pem"
#define DEVICE_PATH "/data/vector-panel/device"
#define SESSION_PATH "/run/vector-panel/session"
#define JDOC_DIR "/data/data/com.anki.victor/persistent/jdocs"
#define CONNECT_URL "https://vector-quietos-panel.goofy-knuckle.workers.dev"

typedef struct {
  char pin[16];
  int pin_shown;
  int menu;
  char screen[32];
} PanelState;

typedef struct {
  char *data;
  size_t len;
} Buf;

static size_t WriteBuf(char *ptr, size_t size, size_t nmemb, void *userdata) {
  Buf *buf = userdata;
  size_t n = size * nmemb;
  char *next = realloc(buf->data, buf->len + n + 1);
  if (!next) return 0;
  buf->data = next;
  memcpy(buf->data + buf->len, ptr, n);
  buf->len += n;
  buf->data[buf->len] = 0;
  return n;
}

static void Trim(char *s) {
  size_t n = strlen(s);
  while (n && (s[n - 1] == '\n' || s[n - 1] == '\r' || s[n - 1] == ' ')) s[--n] = 0;
}

static int ReadFile(const char *path, char *out, size_t cap) {
  FILE *f = fopen(path, "r");
  if (!f) return -1;
  size_t n = fread(out, 1, cap - 1, f);
  fclose(f);
  out[n] = 0;
  return 0;
}

static void WriteFile(const char *path, const char *text) {
  FILE *f = fopen(path, "w");
  if (!f) return;
  fputs(text, f);
  fclose(f);
}

static void ReadState(PanelState *st) {
  memset(st, 0, sizeof(*st));
  snprintf(st->screen, sizeof(st->screen), "None");
  char text[256];
  if (ReadFile(STATE_PATH, text, sizeof(text)) != 0) return;
  char *save = NULL;
  for (char *line = strtok_r(text, "\n", &save); line; line = strtok_r(NULL, "\n", &save)) {
    if (!strncmp(line, "pin=", 4)) snprintf(st->pin, sizeof(st->pin), "%s", line + 4);
    else if (!strncmp(line, "pin_shown=", 10)) st->pin_shown = atoi(line + 10);
    else if (!strncmp(line, "menu=", 5)) st->menu = atoi(line + 5);
    else if (!strncmp(line, "screen=", 7)) snprintf(st->screen, sizeof(st->screen), "%s", line + 7);
  }
}

static void DeviceId(char *out, size_t cap) {
  mkdir("/data/vector-panel", 0755);
  if (ReadFile(DEVICE_PATH, out, cap) == 0) {
    Trim(out);
    if (out[0]) return;
  }
  unsigned char raw[8];
  int fd = open("/dev/urandom", O_RDONLY);
  if (fd >= 0) {
    if (read(fd, raw, sizeof(raw)) != (ssize_t)sizeof(raw)) memset(raw, 0, sizeof(raw));
    close(fd);
  }
  snprintf(out, cap, "%02x%02x%02x%02x%02x%02x%02x%02x",
           raw[0], raw[1], raw[2], raw[3], raw[4], raw[5], raw[6], raw[7]);
  WriteFile(DEVICE_PATH, out);
}

static int JsonBool(const char *json, const char *key, int fallback) {
  char pat[64];
  snprintf(pat, sizeof(pat), "\"%s\"", key);
  const char *p = strstr(json, pat);
  if (!p) return fallback;
  p = strchr(p + strlen(pat), ':');
  if (!p) return fallback;
  while (*p && (*p == ':' || *p == ' ')) p++;
  if (!strncmp(p, "true", 4) || *p == '1') return 1;
  if (!strncmp(p, "false", 5) || *p == '0') return 0;
  return fallback;
}

static int JsonInt(const char *json, const char *key, int fallback) {
  char pat[64];
  snprintf(pat, sizeof(pat), "\"%s\"", key);
  const char *p = strstr(json, pat);
  if (!p) return fallback;
  p = strchr(p + strlen(pat), ':');
  if (!p) return fallback;
  return atoi(p + 1);
}

static void JsonString(const char *json, const char *key, char *out, size_t cap) {
  out[0] = 0;
  char pat[64];
  snprintf(pat, sizeof(pat), "\"%s\"", key);
  const char *p = strstr(json, pat);
  if (!p) return;
  p = strchr(p + strlen(pat), ':');
  if (!p) return;
  p = strchr(p, '"');
  if (!p) return;
  p++;
  size_t n = 0;
  while (*p && *p != '"' && n + 1 < cap) {
    if (*p == '\\' && p[1]) p++;
    out[n++] = *p++;
  }
  out[n] = 0;
}

static float JsonFloat(const char *json, const char *key, float fallback) {
  char pat[64];
  snprintf(pat, sizeof(pat), "\"%s\"", key);
  const char *p = strstr(json, pat);
  if (!p) return fallback;
  p = strchr(p + strlen(pat), ':');
  if (!p) return fallback;
  return strtof(p + 1, NULL);
}

static void AppendSettings(char *body, size_t cap) {
  char robot[8192] = {0};
  char account[4096] = {0};
  char eyes[4096] = {0};
  ReadFile(JDOC_DIR "/vic.RobotSettings.json", robot, sizeof(robot));
  ReadFile(JDOC_DIR "/vic.AccountSettings.json", account, sizeof(account));
  ReadFile(JDOC_DIR "/vic.UserEntitlements.json", eyes, sizeof(eyes));

  char location[128] = "San Francisco, California, United States";
  char locale[32] = "en-US";
  char zone[64] = "America/Los_Angeles";
  char appLocale[32] = "en-US";
  JsonString(robot, "default_location", location, sizeof(location));
  JsonString(robot, "locale", locale, sizeof(locale));
  JsonString(robot, "time_zone", zone, sizeof(zone));
  JsonString(account, "app_locale", appLocale, sizeof(appLocale));
  if (!appLocale[0]) JsonString(account, "APP_LOCALE", appLocale, sizeof(appLocale));

  int kick = JsonBool(eyes, "kickstarter_eyes", -1);
  if (kick < 0) kick = JsonBool(eyes, "KICKSTARTER_EYES", 0);
  int data = JsonBool(account, "data_collection", -1);
  if (data < 0) data = JsonBool(account, "DATA_COLLECTION", 1);

  char line[1024];
  snprintf(line, sizeof(line),
           "clock_24_hour=%d\n"
           "eye_color=%d\n"
           "custom_hue=%.4f\n"
           "custom_saturation=%.4f\n"
           "custom_enabled=%d\n"
           "default_location=%s\n"
           "dist_is_metric=%d\n"
           "locale=%s\n"
           "master_volume=%d\n"
           "temp_is_fahrenheit=%d\n"
           "time_zone=%s\n"
           "button_wakeword=%d\n"
           "data_collection=%d\n"
           "app_locale=%s\n"
           "kickstarter_eyes=%d\n",
           JsonBool(robot, "clock_24_hour", 0),
           JsonInt(robot, "eye_color", 0),
           JsonFloat(robot, "hue", 0),
           JsonFloat(robot, "saturation", 0),
           JsonBool(robot, "enabled", 0),
           location,
           JsonBool(robot, "dist_is_metric", 0),
           locale,
           JsonInt(robot, "master_volume", 4),
           JsonBool(robot, "temp_is_fahrenheit", 1),
           zone,
           JsonInt(robot, "button_wakeword", 0),
           data,
           appLocale,
           kick);
  strncat(body, line, cap - strlen(body) - 1);
}

static int Http(const char *url, const char *post, Buf *out) {
  CURL *curl = curl_easy_init();
  if (!curl) return -1;
  out->data = NULL;
  out->len = 0;
  curl_easy_setopt(curl, CURLOPT_URL, url);
  curl_easy_setopt(curl, CURLOPT_WRITEFUNCTION, WriteBuf);
  curl_easy_setopt(curl, CURLOPT_WRITEDATA, out);
  curl_easy_setopt(curl, CURLOPT_TIMEOUT, 12L);
  curl_easy_setopt(curl, CURLOPT_CAINFO, CA_PATH);
  curl_easy_setopt(curl, CURLOPT_FOLLOWLOCATION, 1L);
  if (post) {
    curl_easy_setopt(curl, CURLOPT_POSTFIELDS, post);
    struct curl_slist *headers = curl_slist_append(NULL, "Content-Type: text/plain");
    curl_easy_setopt(curl, CURLOPT_HTTPHEADER, headers);
  }
  CURLcode rc = curl_easy_perform(curl);
  long code = 0;
  curl_easy_getinfo(curl, CURLINFO_RESPONSE_CODE, &code);
  curl_easy_cleanup(curl);
  if (rc != CURLE_OK || code < 200 || code >= 300) {
    fprintf(stderr, "panel http failed rc=%d http=%ld\n", (int)rc, code);
    free(out->data);
    out->data = NULL;
    return -1;
  }
  return 0;
}

static void UrlEncode(const char *in, char *out, size_t cap);

static int PostFrame(const char *url, const unsigned char *data, size_t len) {
  CURL *curl = curl_easy_init();
  if (!curl) return -1;
  curl_easy_setopt(curl, CURLOPT_URL, url);
  curl_easy_setopt(curl, CURLOPT_POST, 1L);
  curl_easy_setopt(curl, CURLOPT_POSTFIELDS, data);
  curl_easy_setopt(curl, CURLOPT_POSTFIELDSIZE, (long)len);
  curl_easy_setopt(curl, CURLOPT_TIMEOUT, 8L);
  curl_easy_setopt(curl, CURLOPT_CAINFO, CA_PATH);
  curl_easy_setopt(curl, CURLOPT_FOLLOWLOCATION, 1L);
  struct curl_slist *headers = curl_slist_append(NULL, "Content-Type: application/octet-stream");
  curl_easy_setopt(curl, CURLOPT_HTTPHEADER, headers);
  CURLcode rc = curl_easy_perform(curl);
  long code = 0;
  curl_easy_getinfo(curl, CURLINFO_RESPONSE_CODE, &code);
  curl_slist_free_all(headers);
  curl_easy_cleanup(curl);
  return rc == CURLE_OK && code >= 200 && code < 300 ? 0 : -1;
}

static void UploadFrame(const char *base, const char *device) {
  FILE *file = fopen(FRAME_PATH, "rb");
  if (!file) return;
  unsigned char frame[8 + 184 * 96 * 2];
  size_t n = fread(frame, 1, sizeof(frame), file);
  fclose(file);
  if (n != sizeof(frame) || memcmp(frame, "VFCE", 4) != 0) return;

  char encoded[96];
  UrlEncode(device, encoded, sizeof(encoded));
  char url[420];
  snprintf(url, sizeof(url), "%s/api/robot/frame?device=%s", CONNECT_URL, encoded);
  PostFrame(url, frame, n);
  if (base && base[0] && strcmp(base, CONNECT_URL) != 0) {
    snprintf(url, sizeof(url), "%s/api/robot/frame?device=%s", base, encoded);
    PostFrame(url, frame, n);
  }
}

static void UrlEncode(const char *in, char *out, size_t cap) {
  static const char *hex = "0123456789ABCDEF";
  size_t n = 0;
  for (; *in && n + 4 < cap; in++) {
    unsigned char c = (unsigned char)*in;
    if (isalnum(c) || c == '-' || c == '_' || c == '.' || c == '~') out[n++] = (char)c;
    else {
      out[n++] = '%';
      out[n++] = hex[c >> 4];
      out[n++] = hex[c & 15];
    }
  }
  out[n] = 0;
}

static void EngineCall(const char *func, const char *args) {
  char encFunc[128], encArgs[512], url[768];
  UrlEncode(func, encFunc, sizeof(encFunc));
  UrlEncode(args ? args : "", encArgs, sizeof(encArgs));
  snprintf(url, sizeof(url), "http://127.0.0.1:8888/consolefunccall?func=%s&args=%s", encFunc, encArgs);
  Buf out = {0};
  CURL *curl = curl_easy_init();
  if (!curl) return;
  curl_easy_setopt(curl, CURLOPT_URL, url);
  curl_easy_setopt(curl, CURLOPT_WRITEFUNCTION, WriteBuf);
  curl_easy_setopt(curl, CURLOPT_WRITEDATA, &out);
  curl_easy_setopt(curl, CURLOPT_TIMEOUT, 4L);
  CURLcode rc = curl_easy_perform(curl);
  curl_easy_cleanup(curl);
  fprintf(stderr, "engine %s %s rc=%d %s\n", func, args ? args : "", (int)rc, out.data ? out.data : "");
  free(out.data);
}

static const char *LineValue(const char *text, const char *key, char *out, size_t cap) {
  out[0] = 0;
  size_t keyLen = strlen(key);
  const char *p = text;
  while (p && *p) {
    if (!strncmp(p, key, keyLen) && p[keyLen] == '=') {
      p += keyLen + 1;
      size_t n = 0;
      while (*p && *p != '\n' && *p != '\r' && n + 1 < cap) out[n++] = *p++;
      out[n] = 0;
      return out;
    }
    p = strchr(p, '\n');
    if (p) p++;
  }
  return out;
}

static void ApplySettings(const char *resp) {
  mkdir("/run/vector-panel", 0755);
  FILE *file = fopen("/run/vector-panel/apply.tmp", "w");
  if (!file) return;
  const char *p = resp;
  while (p && *p) {
    if (!strncmp(p, "set.", 4)) {
      const char *eq = strchr(p, '=');
      const char *nl = strchr(p, '\n');
      if (eq && (!nl || eq < nl)) {
        fprintf(file, "%.*s\n", (int)((nl ? nl : p + strlen(p)) - (p + 4)), p + 4);
      }
    }
    p = strchr(p, '\n');
    if (p) p++;
  }
  fclose(file);
  rename("/run/vector-panel/apply.tmp", "/run/vector-panel/apply");
  EngineCall("DebugApplyPanelSettings", "");
}

int main(void) {
  curl_global_init(CURL_GLOBAL_DEFAULT);
  char device[40];
  DeviceId(device, sizeof(device));
  char session[40] = {0};
  ReadFile(SESSION_PATH, session, sizeof(session));
  Trim(session);
  int unlocked = session[0] ? 1 : 0;
  char accepted[16] = {0};

  for (;;) {
    char base[256] = {0};
    if (ReadFile(URL_PATH, base, sizeof(base)) != 0) {
      sleep(5);
      continue;
    }
    Trim(base);
    if (!base[0]) {
      sleep(5);
      continue;
    }

    PanelState st;
    ReadState(&st);
    // The face can already be drawing the PIN while the shown flag is late.
    // A pairing screen with the current PIN counts as showing it.
    if (!st.pin_shown && st.pin[0] && !strcmp(st.screen, "Pairing")) st.pin_shown = 1;
    char body[4096];
    snprintf(body, sizeof(body),
             "device=%s\npin=%s\npin_shown=%d\nmenu=%d\nscreen=%s\nunlocked=%d\nsession=%s\naccepted_code=%s\nunlock_result=%s\n",
             device, st.pin_shown ? st.pin : "", st.pin_shown, st.menu, st.screen, unlocked, session, accepted, "none");
    AppendSettings(body, sizeof(body));

    char url[320];
    snprintf(url, sizeof(url), "%s/api/robot/sync", CONNECT_URL);
    Buf resp = {0};
    int synced = Http(url, body, &resp);
    if (strcmp(base, CONNECT_URL) != 0) {
      Buf other = {0};
      snprintf(url, sizeof(url), "%s/api/robot/sync", base);
      if (Http(url, body, &other) == 0 && other.data) {
        char otherCode[32] = {0};
        LineValue(other.data, "unlock_code", otherCode, sizeof(otherCode));
        if (synced != 0 || otherCode[0]) {
          free(resp.data);
          resp = other;
          synced = 0;
        } else {
          free(other.data);
        }
      }
    }
    if (synced == 0 && resp.data) {
      char code[32], command[64];
      LineValue(resp.data, "unlock_code", code, sizeof(code));
      LineValue(resp.data, "command_id", command, sizeof(command));
      if (code[0] && st.pin[0]) {
        if (!strcmp(code, st.pin)) {
          if (!session[0]) {
            unsigned char raw[8];
            int fd = open("/dev/urandom", O_RDONLY);
            if (fd >= 0) {
              read(fd, raw, sizeof(raw));
              close(fd);
            }
            snprintf(session, sizeof(session), "%02x%02x%02x%02x%02x%02x%02x%02x",
                     raw[0], raw[1], raw[2], raw[3], raw[4], raw[5], raw[6], raw[7]);
            WriteFile(SESSION_PATH, session);
          }
          unlocked = 1;
          snprintf(accepted, sizeof(accepted), "%s", code);
          fprintf(stderr, "panel unlocked\n");
        } else {
          fprintf(stderr, "panel unlock code rejected\n");
        }
      }
      if (unlocked && command[0] && strstr(resp.data, "set.")) {
        ApplySettings(resp.data);
        sleep(1);
      }
      free(resp.data);
    }
    // Keep the panel face close to the screen Vector is drawing.
    for (int i = 0; i < 8; i++) {
      UploadFrame(base, device);
      usleep(250000);
    }
  }
}
