/*
 * Fica entre o controle e o Android. Pega cada controle só para si, cria uma cópia idêntica dele e repassa tudo, menos
 * as teclas pedidas pelo TCL Glass, que saem por aqui como texto. É o único ponto antes da TCL.
 *
 * Seguro por construção: se este programa parar, travar a conversa ou perder a TV Glass, o sistema solta o controle
 * original no mesmo instante e ele volta a funcionar como veio de fábrica.
 *
 *   entra:  i 139 114 ...  teclas separadas      l / n  aprender a próxima / desistir
 *           p 139          aperta pela cópia      .     estou vivo
 *   sai:    k código 1|0   apertou | soltou       L código  aprendida
 *           R n            controles ativos       D nome    E erro      .
 */
#include <errno.h>
#include <fcntl.h>
#include <linux/input.h>
#include <linux/uinput.h>
#include <poll.h>
#include <signal.h>
#include <stdio.h>
#include <stdlib.h>
#include <string.h>
#include <sys/ioctl.h>
#include <time.h>
#include <unistd.h>

#define MAXDEV 12
#define MARK "tclglass"
#define BITS(n) (((n) + 8 * sizeof(long) - 1) / (8 * sizeof(long)))
#define HAS(a, b) ((a)[(b) / (8 * sizeof(long))] >> ((b) % (8 * sizeof(long))) & 1)

struct dev { int in, out, num, n, grabbed; long long born; struct input_event ev[64]; };
static struct dev devs[MAXDEV];
static int count, want[32], wants, learning, swallow = -1, told = -1;

static long long now(void) { struct timespec t; clock_gettime(CLOCK_MONOTONIC, &t); return t.tv_sec * 1000LL + t.tv_nsec / 1000000; }
static void say(const char *f, int a, int b) { char s[64]; int n = snprintf(s, sizeof s, f, a, b); if (write(1, s, n) != n) _exit(0); }
static int wanted(int code) { for (int i = 0; i < wants; i++) if (want[i] == code) return 1; return 0; }
/* setas, OK, voltar, início, ligar e volume nunca viram o botão do menu */
static int common(int c) {
    static const int k[] = {KEY_UP, KEY_DOWN, KEY_LEFT, KEY_RIGHT, KEY_ENTER, KEY_SELECT, KEY_OK, KEY_REPLY, KEY_BACK, KEY_EXIT, KEY_ESC, KEY_HOME, KEY_HOMEPAGE,
            KEY_POWER, KEY_SLEEP, KEY_WAKEUP, KEY_VOLUMEUP, KEY_VOLUMEDOWN, KEY_MUTE, KEY_CHANNELUP, KEY_CHANNELDOWN};
    for (unsigned i = 0; i < sizeof k / sizeof *k; i++) if (k[i] == c) return 1;
    return 0;
}

/* Um grupo de eventos termina em SYN. Tira dele as teclas separadas e devolve quantos eventos sobraram. */
static int filter(struct input_event *ev, int n) {
    int out = 0, real = 0;
    for (int i = 0; i < n; i++) {
        struct input_event e = ev[i];
        if (e.type == EV_KEY) {
            int mine = 0;
            if (learning && e.value == 1 && !common(e.code)) { learning = 0; swallow = e.code; mine = 1; say("L %d\n", e.code, 0); }
            else if (e.code == swallow) { mine = 1; if (e.value == 0) swallow = -1; }
            else if (wanted(e.code)) { mine = 1; if (e.value != 2) say("k %d %d\n", e.code, e.value); }
            if (mine) { if (out && ev[out - 1].type == EV_MSC) { out--; if (real) real--; } continue; }
        }
        if (e.type != EV_SYN) real++;
        ev[out++] = e;
    }
    return real ? out : 0;
}
static void feed(struct dev *d, struct input_event e) {
    if (d->n < 63) d->ev[d->n++] = e;
    if (e.type != EV_SYN || e.code != SYN_REPORT) return;
    int n = filter(d->ev, d->n);
    if (n && write(d->out, d->ev, n * sizeof e) < 0) { }
    d->n = 0;
}

static void drop(int i) {
    if (devs[i].grabbed) ioctl(devs[i].in, EVIOCGRAB, 0);
    ioctl(devs[i].out, UI_DEV_DESTROY);
    close(devs[i].out); close(devs[i].in);
    devs[i] = devs[--count];
}
static void copy(int in, int out, int type, int max, unsigned long set) {
    unsigned long b[BITS(KEY_MAX + 1)] = {0};
    if (ioctl(in, EVIOCGBIT(type, sizeof b), b) < 0) return;
    for (int i = 0; i <= max; i++) if (HAS(b, i)) { ioctl(out, UI_SET_EVBIT, type); ioctl(out, set, i); }
}
static void look(void) {
    for (int n = 0; n < 32 && count < MAXDEV; n++) {
        int known = 0;
        for (int i = 0; i < count; i++) if (devs[i].num == n) known = 1;
        if (known) continue;
        char path[40], name[80] = "", phys[80] = "";
        snprintf(path, sizeof path, "/dev/input/event%d", n);
        int in = open(path, O_RDWR | O_NONBLOCK | O_CLOEXEC);
        if (in < 0) in = open(path, O_RDONLY | O_NONBLOCK | O_CLOEXEC);
        if (in < 0) { if (errno == EACCES && told != 1) { told = 1; say("E entrada %d\n", errno, 0); } continue; }
        unsigned long keys[BITS(KEY_MAX + 1)] = {0}, down[BITS(KEY_MAX + 1)] = {0};
        ioctl(in, EVIOCGPHYS(sizeof phys - 1), phys);
        ioctl(in, EVIOCGNAME(sizeof name - 1), name);
        ioctl(in, EVIOCGBIT(EV_KEY, sizeof keys), keys);
        ioctl(in, EVIOCGKEY(sizeof down), down);
        int busy = 0;
        for (unsigned i = 0; i < BITS(KEY_MAX + 1); i++) if (down[i]) busy = 1;       /* tecla apertada: tenta na próxima volta */
        if (!strcmp(phys, MARK) || busy || !HAS(keys, KEY_VOLUMEUP) && !HAS(keys, KEY_MENU)) { close(in); continue; }
        int out = open("/dev/uinput", O_WRONLY | O_NONBLOCK | O_CLOEXEC);
        if (out < 0) { if (told != 2) { told = 2; say("E copia %d\n", errno, 0); } close(in); return; }
        struct uinput_user_dev u;
        memset(&u, 0, sizeof u);
        snprintf(u.name, sizeof u.name, "%s", name);
        ioctl(in, EVIOCGID, &u.id);          /* mesmo fabricante e modelo: o Android usa o mesmo mapa de teclas */
        copy(in, out, EV_KEY, KEY_MAX, UI_SET_KEYBIT);
        copy(in, out, EV_REL, REL_MAX, UI_SET_RELBIT);
        copy(in, out, EV_MSC, MSC_MAX, UI_SET_MSCBIT);
        copy(in, out, EV_SW, SW_MAX, UI_SET_SWBIT);
        copy(in, out, EV_ABS, ABS_MAX, UI_SET_ABSBIT);
        for (int a = 0; a <= ABS_MAX; a++) {
            struct input_absinfo ai;
            if (ioctl(in, EVIOCGABS(a), &ai) >= 0) { u.absmin[a] = ai.minimum; u.absmax[a] = ai.maximum; u.absfuzz[a] = ai.fuzz; u.absflat[a] = ai.flat; }
        }
        ioctl(out, UI_SET_PHYS, MARK);
        if (write(out, &u, sizeof u) != sizeof u || ioctl(out, UI_DEV_CREATE) < 0) { if (told != 3) { told = 3; say("E criar %d\n", errno, 0); } close(out); close(in); return; }
        struct dev *d = &devs[count++];
        memset(d, 0, sizeof *d);
        d->in = in; d->out = out; d->num = n; d->born = now();
        for (char *c = name; *c; c++) if (*c < 32 || *c > 126) *c = '?';
        char s[120]; int l = snprintf(s, sizeof s, "D %s\n", name);
        if (write(1, s, l) != l) _exit(0);
    }
}
static void press(int code) {
    for (int i = 0; i < count; i++) {
        unsigned long keys[BITS(KEY_MAX + 1)] = {0};
        ioctl(devs[i].in, EVIOCGBIT(EV_KEY, sizeof keys), keys);
        if (!HAS(keys, code) || !devs[i].grabbed) continue;
        for (int v = 1; v >= 0; v--) {
            struct input_event e[2];
            memset(e, 0, sizeof e);
            e[0].type = EV_KEY; e[0].code = code; e[0].value = v; e[1].type = EV_SYN;
            if (write(devs[i].out, e, sizeof e) < 0) { }
            usleep(60000);
        }
        return;
    }
}
static void order(char *s) {
    if (*s == 'i') { wants = 0; for (char *t = strtok(s + 1, " "); t && wants < 32; t = strtok(NULL, " ")) want[wants++] = atoi(t); }
    else if (*s == 'l') learning = 1;
    else if (*s == 'n') learning = 0;
    else if (*s == 'p') press(atoi(s + 1));
}

int main(int argc, char **argv) {
    char line[256]; int len = 0, ready = -1;
    long long heard = now(), looked = 0, beat = 0;
    int test = argc > 3 && !strcmp(argv[1], "teste");
    signal(SIGHUP, SIG_DFL);
    if (test) { devs[0].in = open(argv[2], O_RDONLY | O_NONBLOCK); devs[0].out = open(argv[3], O_WRONLY | O_CREAT | O_TRUNC, 0600); devs[0].grabbed = 1; devs[0].num = 99; count = 1; }
    for (;;) {
        long long t = now();
        if (t - heard > 12000) return 0;                 /* o TCL Glass sumiu: devolve o controle */
        if (!test && t - looked > 3000) { looked = t; look(); }
        for (int i = 0; i < count; i++)                    /* o Android precisa conhecer a cópia antes de perder o original */
            if (!devs[i].grabbed && t - devs[i].born > 900) {
                if (ioctl(devs[i].in, EVIOCGRAB, 1) < 0) { drop(i--); continue; }
                devs[i].grabbed = 1;
            }
        int on = 0;
        for (int i = 0; i < count; i++) on += devs[i].grabbed;
        if (on != ready) { ready = on; say("R %d\n", on, 0); }
        if (t - beat > 2500) { beat = t; say(".\n", 0, 0); }
        struct pollfd p[MAXDEV + 1];
        p[0].fd = 0; p[0].events = POLLIN;
        for (int i = 0; i < count; i++) { p[i + 1].fd = devs[i].in; p[i + 1].events = POLLIN; }
        int had = count;
        if (poll(p, had + 1, 300) < 0 && errno != EINTR) return 1;
        if (p[0].revents) {
            char b[256]; int n = read(0, b, sizeof b);
            if (n == 0 || n < 0 && errno != EAGAIN && errno != EINTR) return 0;
            for (int i = 0; i < n; i++) {
                heard = t;
                if (b[i] == '\n') { line[len] = 0; if (len) order(line); len = 0; }
                else if (len < 255) line[len++] = b[i];
            }
        }
        for (int i = had - 1; i >= 0; i--) {
            if (!p[i + 1].revents) continue;
            struct input_event e; int r;
            while ((r = read(devs[i].in, &e, sizeof e)) == sizeof e) if (devs[i].grabbed) feed(&devs[i], e);
            if (test ? r == 0 : r < 0 && errno != EAGAIN && errno != EINTR) { if (test) return 0; drop(i); }     /* controle desligou ou dormiu */
        }
    }
}
