/*
 * kazanrootd — root-помощник Kazan Keymapper.
 *
 * Запускается через `su`. Общается с приложением текстом через stdin/stdout.
 *
 * Команды (stdin):
 *   INIT <w> <h>        создать виртуальный сенсорный экран (размер в «естественной» ориентации)
 *   T <slot> <x> <y>    палец slot: нажать или переместить в (x, y)
 *   U <slot>            отпустить палец slot
 *   GRAB <0|1>          забрать (1) или вернуть (0) клавиатуру и мышь у Android
 *   QUIT                выйти
 *
 * Ответы (stdout):
 *   READY               виртуальный экран создан
 *   D <имя>             найдено внешнее устройство ввода
 *   K <код> <0|1>       клавиша или кнопка мыши (коды Linux)
 *   R <dx> <dy>         относительное движение мыши
 *   W <±1>              колесо
 *   E <текст>           ошибка
 *
 * Помощник читает только внешние USB/Bluetooth устройства; тачскрин и кнопки телефона не трогает.
 */
#define _GNU_SOURCE
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <unistd.h>
#include <fcntl.h>
#include <errno.h>
#include <poll.h>
#include <dirent.h>
#include <signal.h>
#include <time.h>
#include <stdarg.h>
#include <sys/ioctl.h>
#include <linux/input.h>
#include <linux/uinput.h>

#define MAX_DEV 16
#define MAX_SLOT 16

typedef struct {
    int fd;
    char path[300];
    int dx, dy;
} Dev;

static Dev devs[MAX_DEV];
static int ndev = 0;
static int ufd = -1;
static int want_grab = 0;
static int slot_tid[MAX_SLOT];
static int next_tid = 1;
static int touches = 0;
static int running = 1;

static void out(const char *fmt, ...) __attribute__((format(printf, 1, 2)));
static void out(const char *fmt, ...) {
    char buf[256];
    va_list ap;
    va_start(ap, fmt);
    int n = vsnprintf(buf, sizeof buf - 1, fmt, ap);
    va_end(ap);
    if (n < 0) return;
    if (n > (int)sizeof buf - 2) n = sizeof buf - 2;
    buf[n++] = '\n';
    ssize_t w = write(1, buf, n);
    if (w < 0 && errno != EAGAIN && errno != EINTR) running = 0;
}

static void emit(int type, int code, int value) {
    struct input_event ev;
    memset(&ev, 0, sizeof ev);
    ev.type = type;
    ev.code = code;
    ev.value = value;
    if (ufd >= 0) {
        ssize_t w = write(ufd, &ev, sizeof ev);
        (void)w;
    }
}

static int create_touch(int w, int h) {
    int fd = open("/dev/uinput", O_WRONLY | O_NONBLOCK);
    if (fd < 0) fd = open("/dev/input/uinput", O_WRONLY | O_NONBLOCK);
    if (fd < 0) {
        out("E uinput open: %s", strerror(errno));
        return -1;
    }
    ioctl(fd, UI_SET_EVBIT, EV_SYN);
    ioctl(fd, UI_SET_EVBIT, EV_KEY);
    ioctl(fd, UI_SET_KEYBIT, BTN_TOUCH);
    ioctl(fd, UI_SET_EVBIT, EV_ABS);
    ioctl(fd, UI_SET_ABSBIT, ABS_MT_SLOT);
    ioctl(fd, UI_SET_ABSBIT, ABS_MT_TRACKING_ID);
    ioctl(fd, UI_SET_ABSBIT, ABS_MT_POSITION_X);
    ioctl(fd, UI_SET_ABSBIT, ABS_MT_POSITION_Y);
    ioctl(fd, UI_SET_PROPBIT, INPUT_PROP_DIRECT);

    struct uinput_user_dev dev;
    memset(&dev, 0, sizeof dev);
    snprintf(dev.name, UINPUT_MAX_NAME_SIZE, "kazan-touch");
    dev.id.bustype = BUS_VIRTUAL;
    dev.id.vendor = 0x4b5a;
    dev.id.product = 0x0001;
    dev.id.version = 1;
    dev.absmin[ABS_MT_SLOT] = 0;
    dev.absmax[ABS_MT_SLOT] = MAX_SLOT - 1;
    dev.absmin[ABS_MT_TRACKING_ID] = 0;
    dev.absmax[ABS_MT_TRACKING_ID] = 65535;
    dev.absmin[ABS_MT_POSITION_X] = 0;
    dev.absmax[ABS_MT_POSITION_X] = w - 1;
    dev.absmin[ABS_MT_POSITION_Y] = 0;
    dev.absmax[ABS_MT_POSITION_Y] = h - 1;
    if (write(fd, &dev, sizeof dev) != (ssize_t)sizeof dev) {
        out("E uinput setup: %s", strerror(errno));
        close(fd);
        return -1;
    }
    if (ioctl(fd, UI_DEV_CREATE) < 0) {
        out("E uinput create: %s", strerror(errno));
        close(fd);
        return -1;
    }
    return fd;
}

static void touch_down_or_move(int slot, int x, int y) {
    if (ufd < 0 || slot < 0 || slot >= MAX_SLOT) return;
    emit(EV_ABS, ABS_MT_SLOT, slot);
    if (slot_tid[slot] < 0) {
        slot_tid[slot] = next_tid++;
        if (next_tid > 60000) next_tid = 1;
        emit(EV_ABS, ABS_MT_TRACKING_ID, slot_tid[slot]);
        if (touches == 0) emit(EV_KEY, BTN_TOUCH, 1);
        touches++;
    }
    emit(EV_ABS, ABS_MT_POSITION_X, x);
    emit(EV_ABS, ABS_MT_POSITION_Y, y);
    emit(EV_SYN, SYN_REPORT, 0);
}

static void touch_up(int slot) {
    if (ufd < 0 || slot < 0 || slot >= MAX_SLOT || slot_tid[slot] < 0) return;
    emit(EV_ABS, ABS_MT_SLOT, slot);
    emit(EV_ABS, ABS_MT_TRACKING_ID, -1);
    slot_tid[slot] = -1;
    if (touches > 0) touches--;
    if (touches == 0) emit(EV_KEY, BTN_TOUCH, 0);
    emit(EV_SYN, SYN_REPORT, 0);
}

static void release_all_touches(void) {
    for (int i = 0; i < MAX_SLOT; i++) touch_up(i);
}

static int is_open(const char *path) {
    for (int i = 0; i < ndev; i++)
        if (strcmp(devs[i].path, path) == 0) return 1;
    return 0;
}

static void remove_dev(int i) {
    if (devs[i].fd >= 0) {
        ioctl(devs[i].fd, EVIOCGRAB, 0);
        close(devs[i].fd);
    }
    devs[i] = devs[ndev - 1];
    ndev--;
}

static void scan_devices(void) {
    DIR *d = opendir("/dev/input");
    if (!d) return;
    struct dirent *e;
    while ((e = readdir(d)) != NULL) {
        if (strncmp(e->d_name, "event", 5) != 0) continue;
        char path[300];
        snprintf(path, sizeof path, "/dev/input/%s", e->d_name);
        if (is_open(path) || ndev >= MAX_DEV) continue;

        int fd = open(path, O_RDONLY | O_NONBLOCK);
        if (fd < 0) continue;

        char name[96] = {0};
        ioctl(fd, EVIOCGNAME(sizeof name - 1), name);
        struct input_id id;
        memset(&id, 0, sizeof id);
        ioctl(fd, EVIOCGID, &id);

        /* только внешние USB / Bluetooth, и не наш собственный виртуальный экран */
        int external = (id.bustype == BUS_USB || id.bustype == BUS_BLUETOOTH);
        unsigned char evbits[(EV_MAX + 8) / 8];
        memset(evbits, 0, sizeof evbits);
        ioctl(fd, EVIOCGBIT(0, sizeof evbits), evbits);
        int has_key = (evbits[EV_KEY / 8] >> (EV_KEY % 8)) & 1;
        int has_rel = (evbits[EV_REL / 8] >> (EV_REL % 8)) & 1;

        int is_mt_touch = 0;
        if ((evbits[EV_ABS / 8] >> (EV_ABS % 8)) & 1) {
            unsigned char absbits[(ABS_MAX + 8) / 8];
            memset(absbits, 0, sizeof absbits);
            ioctl(fd, EVIOCGBIT(EV_ABS, sizeof absbits), absbits);
            is_mt_touch = (absbits[ABS_MT_POSITION_X / 8] >> (ABS_MT_POSITION_X % 8)) & 1;
        }

        if (!external || strcmp(name, "kazan-touch") == 0 || is_mt_touch || !(has_key || has_rel)) {
            close(fd);
            continue;
        }

        if (want_grab) ioctl(fd, EVIOCGRAB, 1);
        Dev *dv = &devs[ndev++];
        dv->fd = fd;
        dv->dx = dv->dy = 0;
        snprintf(dv->path, sizeof dv->path, "%s", path);
        out("D %s", name);
    }
    closedir(d);
}

static void apply_grab(void) {
    for (int i = 0; i < ndev; i++) ioctl(devs[i].fd, EVIOCGRAB, want_grab ? 1 : 0);
}

static void handle_line(char *line) {
    int a, b, c;
    if (strncmp(line, "T ", 2) == 0) {
        if (sscanf(line + 2, "%d %d %d", &a, &b, &c) == 3) touch_down_or_move(a, b, c);
    } else if (strncmp(line, "U ", 2) == 0) {
        if (sscanf(line + 2, "%d", &a) == 1) touch_up(a);
    } else if (strncmp(line, "GRAB ", 5) == 0) {
        want_grab = atoi(line + 5) ? 1 : 0;
        apply_grab();
    } else if (strncmp(line, "INIT ", 5) == 0) {
        if (ufd < 0 && sscanf(line + 5, "%d %d", &a, &b) == 2 && a > 0 && b > 0) {
            ufd = create_touch(a, b);
            if (ufd >= 0) out("READY");
        } else if (ufd >= 0) {
            out("READY");
        }
    } else if (strncmp(line, "QUIT", 4) == 0) {
        running = 0;
    }
}

static void read_dev(int i) {
    struct input_event ev[32];
    ssize_t n = read(devs[i].fd, ev, sizeof ev);
    if (n < 0) {
        if (errno == ENODEV || errno == EBADF || errno == EIO) remove_dev(i);
        return;
    }
    if (n == 0) {
        remove_dev(i);
        return;
    }
    int cnt = (int)(n / sizeof(struct input_event));
    for (int k = 0; k < cnt; k++) {
        struct input_event *e = &ev[k];
        if (e->type == EV_KEY) {
            if (e->value == 0 || e->value == 1) out("K %d %d", e->code, e->value);
        } else if (e->type == EV_REL) {
            if (e->code == REL_X) devs[i].dx += e->value;
            else if (e->code == REL_Y) devs[i].dy += e->value;
            else if (e->code == REL_WHEEL && e->value != 0) out("W %d", e->value > 0 ? 1 : -1);
        } else if (e->type == EV_SYN && e->code == SYN_REPORT) {
            if (devs[i].dx != 0 || devs[i].dy != 0) {
                out("R %d %d", devs[i].dx, devs[i].dy);
                devs[i].dx = devs[i].dy = 0;
            }
        }
    }
}

int main(void) {
    signal(SIGPIPE, SIG_IGN);
    for (int i = 0; i < MAX_SLOT; i++) slot_tid[i] = -1;

    char inbuf[512];
    int inlen = 0;
    time_t last_scan = 0;

    scan_devices();
    last_scan = time(NULL);

    while (running) {
        struct pollfd pfd[MAX_DEV + 1];
        pfd[0].fd = 0;
        pfd[0].events = POLLIN;
        pfd[0].revents = 0;
        for (int i = 0; i < ndev; i++) {
            pfd[i + 1].fd = devs[i].fd;
            pfd[i + 1].events = POLLIN;
            pfd[i + 1].revents = 0;
        }
        int r = poll(pfd, ndev + 1, 1000);
        if (r < 0) {
            if (errno == EINTR) continue;
            break;
        }

        if (r > 0 && (pfd[0].revents & (POLLIN | POLLHUP))) {
            ssize_t n = read(0, inbuf + inlen, sizeof inbuf - 1 - inlen);
            if (n <= 0) break;                 /* приложение закрыло канал — выходим */
            inlen += (int)n;
            inbuf[inlen] = 0;
            char *start = inbuf;
            char *nl;
            while ((nl = strchr(start, '\n')) != NULL) {
                *nl = 0;
                handle_line(start);
                start = nl + 1;
            }
            inlen = (int)(inbuf + inlen - start);
            memmove(inbuf, start, inlen);
            if (inlen >= (int)sizeof inbuf - 1) inlen = 0;
        }

        /* индексы устройств могут сдвигаться при remove_dev — идём с конца */
        for (int i = ndev - 1; i >= 0; i--) {
            if (i + 1 < (int)(sizeof pfd / sizeof pfd[0]) && pfd[i + 1].fd == devs[i].fd &&
                (pfd[i + 1].revents & (POLLIN | POLLERR | POLLHUP))) {
                read_dev(i);
            }
        }

        time_t now = time(NULL);
        if (now - last_scan >= 2) {
            scan_devices();
            last_scan = now;
        }
    }

    release_all_touches();
    for (int i = 0; i < ndev; i++) {
        ioctl(devs[i].fd, EVIOCGRAB, 0);
        close(devs[i].fd);
    }
    if (ufd >= 0) {
        ioctl(ufd, UI_DEV_DESTROY);
        close(ufd);
    }
    return 0;
}
