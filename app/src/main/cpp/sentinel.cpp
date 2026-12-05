/*
 * Native integrity sentinel for MLBB Plus (libsentinel.so).
 *
 * The Kotlin gate (IntegrityGuard) is one layer of the launch gate; this is the
 * layer underneath it. It runs inside JNI_OnLoad — i.e. during System.loadLibrary,
 * before any app code can branch — and calls abort() on a confident mismatch, so
 * patching only the Java/smali layer does not bring a modified copy back to life.
 * Deleting this library must also not work: Sentinel.arm() refuses to run a build
 * that cannot load its own sentinel.
 *
 * What it checks (build findings only — a rooted phone or a debugger is never a
 * reason to kill the app, at any layer):
 *   1. The signing certificate of its own APK, read by parsing the APK Signing
 *      Block (v2/v3) of /proc/self/maps' base.apk — no PackageManager, no Java.
 *      Compared against the pin baked in at build time (SENTINEL_PIN_HEX, XOR-
 *      obfuscated with SENTINEL_SALT so the bytes differ on every release and a
 *      binary patch does not transfer between builds). The committed test
 *      certificate (SENTINEL_TEST_KEY_HEX) is exempt, mirroring
 *      SignerKind.resolve: test-signed builds are reported by the card as
 *      informational, never refused — the gate and the card must agree.
 *   2. The process's package name from /proc/self/cmdline vs the application id
 *      this build was compiled for (SENTINEL_APP_PACKAGE) — a renamed package is
 *      tampering even before signatures are considered.
 *
 * Failure policy, matching the Kotlin side exactly: fail OPEN on anything
 * ambiguous (no signing block, unreadable file, parse error, missing pin) — a
 * false "modified copy" on an honest device would lock the owner out of their own
 * app — and fail CLOSED only when a check ran cleanly and disagreed.
 *
 * No logging: a release build does not narrate its own checks to logcat.
 *
 * The same file compiles for the host (-DSENTINEL_HOST_TEST) so the parser and
 * the hash can be unit-tested without a device; see the docs for the fixture.
 */

#include <cstddef>
#include <cstdint>
#include <cstdlib>
#include <cstring>

#ifdef SENTINEL_HOST_TEST
#include <cstdio>
#else
#include <jni.h>
#include <fcntl.h>
#include <unistd.h>
#endif

/* ------------------------------------------------------------------ SHA-256 */

namespace {

struct Sha256 {
    uint32_t state[8];
    uint64_t bitlen;
    unsigned char block[64];
    size_t blocklen;
};

inline uint32_t rotr(uint32_t x, uint32_t n) { return (x >> n) | (x << (32 - n)); }

void sha256_init(Sha256 &h) {
    h.state[0] = 0x6a09e667u; h.state[1] = 0xbb67ae85u;
    h.state[2] = 0x3c6ef372u; h.state[3] = 0xa54ff53au;
    h.state[4] = 0x510e527fu; h.state[5] = 0x9b05688cu;
    h.state[6] = 0x1f83d9abu; h.state[7] = 0x5be0cd19u;
    h.bitlen = 0;
    h.blocklen = 0;
}

void sha256_compress(Sha256 &h, const unsigned char *p) {
    static const uint32_t K[64] = {
        0x428a2f98u, 0x71374491u, 0xb5c0fbcfu, 0xe9b5dba5u,
        0x3956c25bu, 0x59f111f1u, 0x923f82a4u, 0xab1c5ed5u,
        0xd807aa98u, 0x12835b01u, 0x243185beu, 0x550c7dc3u,
        0x72be5d74u, 0x80deb1feu, 0x9bdc06a7u, 0xc19bf174u,
        0xe49b69c1u, 0xefbe4786u, 0x0fc19dc6u, 0x240ca1ccu,
        0x2de92c6fu, 0x4a7484aau, 0x5cb0a9dcu, 0x76f988dau,
        0x983e5152u, 0xa831c66du, 0xb00327c8u, 0xbf597fc7u,
        0xc6e00bf3u, 0xd5a79147u, 0x06ca6351u, 0x14292967u,
        0x27b70a85u, 0x2e1b2138u, 0x4d2c6dfcu, 0x53380d13u,
        0x650a7354u, 0x766a0abbu, 0x81c2c92eu, 0x92722c85u,
        0xa2bfe8a1u, 0xa81a664bu, 0xc24b8b70u, 0xc76c51a3u,
        0xd192e819u, 0xd6990624u, 0xf40e3585u, 0x106aa070u,
        0x19a4c116u, 0x1e376c08u, 0x2748774cu, 0x34b0bcb5u,
        0x391c0cb3u, 0x4ed8aa4au, 0x5b9cca4fu, 0x682e6ff3u,
        0x748f82eeu, 0x78a5636fu, 0x84c87814u, 0x8cc70208u,
        0x90befffau, 0xa4506cebu, 0xbef9a3f7u, 0xc67178f2u
    };
    uint32_t w[64];
    for (int i = 0; i < 16; i++) {
        w[i] = (uint32_t)p[i * 4] << 24 | (uint32_t)p[i * 4 + 1] << 16 |
               (uint32_t)p[i * 4 + 2] << 8 | (uint32_t)p[i * 4 + 3];
    }
    for (int i = 16; i < 64; i++) {
        uint32_t s0 = rotr(w[i - 15], 7) ^ rotr(w[i - 15], 18) ^ (w[i - 15] >> 3);
        uint32_t s1 = rotr(w[i - 2], 17) ^ rotr(w[i - 2], 19) ^ (w[i - 2] >> 10);
        w[i] = w[i - 16] + s0 + w[i - 7] + s1;
    }
    uint32_t a = h.state[0], b = h.state[1], c = h.state[2], d = h.state[3];
    uint32_t e = h.state[4], f = h.state[5], g = h.state[6], hh = h.state[7];
    for (int i = 0; i < 64; i++) {
        uint32_t S1 = rotr(e, 6) ^ rotr(e, 11) ^ rotr(e, 25);
        uint32_t ch = (e & f) ^ (~e & g);
        uint32_t t1 = hh + S1 + ch + K[i] + w[i];
        uint32_t S0 = rotr(a, 2) ^ rotr(a, 13) ^ rotr(a, 22);
        uint32_t maj = (a & b) ^ (a & c) ^ (b & c);
        uint32_t t2 = S0 + maj;
        hh = g; g = f; f = e; e = d + t1;
        d = c; c = b; b = a; a = t1 + t2;
    }
    h.state[0] += a; h.state[1] += b; h.state[2] += c; h.state[3] += d;
    h.state[4] += e; h.state[5] += f; h.state[6] += g; h.state[7] += hh;
}

void sha256_update(Sha256 &h, const unsigned char *p, size_t n) {
    for (size_t i = 0; i < n; i++) {
        h.block[h.blocklen++] = p[i];
        if (h.blocklen == 64) {
            sha256_compress(h, h.block);
            h.bitlen += 512;
            h.blocklen = 0;
        }
    }
}

void sha256_final(Sha256 &h, unsigned char out[32]) {
    uint64_t total = h.bitlen + h.blocklen * 8;
    unsigned char pad = 0x80;
    sha256_update(h, &pad, 1);
    unsigned char zero = 0x00;
    while (h.blocklen != 56) sha256_update(h, &zero, 1);
    unsigned char len[8];
    for (int i = 0; i < 8; i++) len[i] = (unsigned char)(total >> (56 - i * 8));
    sha256_update(h, len, 8);
    for (int i = 0; i < 8; i++) {
        out[i * 4] = (unsigned char)(h.state[i] >> 24);
        out[i * 4 + 1] = (unsigned char)(h.state[i] >> 16);
        out[i * 4 + 2] = (unsigned char)(h.state[i] >> 8);
        out[i * 4 + 3] = (unsigned char)(h.state[i]);
    }
}

void sha256_hex(const unsigned char *data, size_t n, char out[65]) {
    Sha256 h;
    sha256_init(h);
    sha256_update(h, data, n);
    unsigned char digest[32];
    sha256_final(h, digest);
    static const char *digits = "0123456789abcdef";
    for (int i = 0; i < 32; i++) {
        out[i * 2] = digits[digest[i] >> 4];
        out[i * 2 + 1] = digits[digest[i] & 0x0f];
    }
    out[64] = 0;
}

/* ------------------------------------------------- little-endian readers */

struct Cursor {
    const unsigned char *p;
    size_t n;
    size_t off;

    bool u32(uint32_t *out) {
        if (n - off < 4) return false;
        *out = (uint32_t)p[off] | (uint32_t)p[off + 1] << 8 |
               (uint32_t)p[off + 2] << 16 | (uint32_t)p[off + 3] << 24;
        off += 4;
        return true;
    }
    bool u64(uint64_t *out) {
        uint32_t lo, hi;
        if (!u32(&lo) || !u32(&hi)) return false;
        *out = (uint64_t)lo | (uint64_t)hi << 32;
        return true;
    }
    /* Advance over a u32-length-prefixed blob, returning a view of its bytes. */
    bool lp(const unsigned char **view, size_t *len) {
        uint32_t l;
        if (!u32(&l)) return false;
        if (n - off < l) return false;
        *view = p + off;
        *len = l;
        off += l;
        return true;
    }
    /* Skip a u32-length-prefixed blob. */
    bool skip_lp() {
        const unsigned char *v;
        size_t l;
        return lp(&v, &l);
    }
};

bool cursor_from(const unsigned char *p, size_t n, Cursor *c) {
    c->p = p;
    c->n = n;
    c->off = 0;
    return true;
}

/* ------------------------------------------------- APK Signing Block parse */

/* id-value pair ids inside the APK Signing Block. */
const uint32_t kSigV2Id = 0x7109871au;
const uint32_t kSigV3Id = 0xf05368c0u;

/*
 * A tail window of an APK: buf holds the LAST n bytes of a file of total bytes,
 * so absolute file offsets translate into the buffer by subtracting base.
 */
struct Window {
    const unsigned char *p;
    size_t n;
    uint64_t base; /* absolute offset of p[0] */
};

const unsigned char *window_at(const Window &w, uint64_t abs, size_t need) {
    if (abs < w.base) return nullptr;
    uint64_t idx = abs - w.base;
    if (idx + need < idx || idx + need > w.n) return nullptr;
    return w.p + idx;
}

/*
 * Extract the SHA-256 of the first signing certificate from an APK by reading
 * its APK Signing Block (works for v2 and v3 signer structures, whose signed
 * data both carry the certificates sequence as the second length-prefixed
 * field). Returns false when no signature block or no certificate can be
 * found — the caller treats that as "no claim", never as tampering.
 */
bool apk_signer_cert_sha256(const Window &apk, char out_hex[65]) {
    if (apk.n < 22 + 32) return false;

    /* EOCD: signature 0x06054b50, within the last 64 KiB + 22 bytes. */
    size_t tail = apk.n < 65558 ? apk.n : 65558;
    size_t eocd = (size_t)-1;
    for (size_t i = apk.n - 22; ; i--) {
        if (apk.p[i] == 0x50 && apk.p[i + 1] == 0x4b && apk.p[i + 2] == 0x05 && apk.p[i + 3] == 0x06) {
            eocd = i;
            break;
        }
        if (i <= apk.n - tail) return false;
    }

    Cursor cd;
    cursor_from(apk.p + eocd + 12, apk.n - (eocd + 12), &cd);
    uint32_t cd_size_unused, cd_offset;
    if (!cd.u32(&cd_size_unused) || !cd.u32(&cd_offset)) return false;
    if ((uint64_t)cd_offset + 22 > apk.base + apk.n) return false;

    /* APK Signing Block footer sits immediately before the central directory:
       u64 block size, then the 16-byte magic "APK Sig Block 42". */
    if (cd_offset < 24) return false;
    const unsigned char *footer = window_at(apk, cd_offset - 24, 24);
    if (!footer || memcmp(footer + 8, "APK Sig Block 42", 16) != 0) return false;
    uint64_t block_size;
    Cursor fs;
    cursor_from(footer, 8, &fs);
    if (!fs.u64(&block_size)) return false;
    if (block_size < 24 || (uint64_t)cd_offset < block_size + 8) return false;
    uint64_t block_start = cd_offset - block_size - 8;

    /* The head of the block mirrors the size; verify before trusting offsets. */
    const unsigned char *head = window_at(apk, block_start, 8);
    Cursor hs;
    if (!head) return false;
    cursor_from(head, 8, &hs);
    uint64_t head_size;
    if (!hs.u64(&head_size) || head_size != block_size) return false;

    /* Pairs region: everything between the two size fields. */
    if (block_size - 24 > (uint64_t)1 << 24) return false;
    size_t pairs_len = (size_t)(block_size - 24);
    const unsigned char *pairs_at = window_at(apk, block_start + 8, pairs_len);
    if (!pairs_at) return false;
    Cursor pairs;
    cursor_from(pairs_at, pairs_len, &pairs);

    while (pairs.off < pairs.n) {
        uint64_t pair_len;
        if (!pairs.u64(&pair_len)) return false;
        if (pair_len < 4 || pair_len - 4 > pairs.n - pairs.off) return false;
        Cursor pair;
        cursor_from(pairs.p + pairs.off, (size_t)pair_len, &pair);
        pairs.off += (size_t)pair_len;

        uint32_t id;
        if (!pair.u32(&id)) return false;
        if (id != kSigV2Id && id != kSigV3Id) continue;

        /* value = length-prefixed signers; first signer's signed data holds the
           certificates as its second length-prefixed field. */
        const unsigned char *signers;
        size_t signers_len;
        if (!pair.lp(&signers, &signers_len)) return false;
        Cursor s;
        cursor_from(signers, signers_len, &s);
        const unsigned char *signer;
        size_t signer_len;
        if (!s.lp(&signer, &signer_len)) return false;
        /* signer = [lp signedData][lp signatures][lp publicKey]; unwrap signedData. */
        Cursor sg;
        cursor_from(signer, signer_len, &sg);
        const unsigned char *signed_data;
        size_t signed_data_len;
        if (!sg.lp(&signed_data, &signed_data_len)) return false;
        Cursor sd;
        cursor_from(signed_data, signed_data_len, &sd);
        if (!sd.skip_lp()) return false; /* digests */
        const unsigned char *certs;
        size_t certs_len;
        if (!sd.lp(&certs, &certs_len)) return false;
        Cursor cl;
        cursor_from(certs, certs_len, &cl);
        const unsigned char *cert;
        size_t cert_len;
        if (!cl.lp(&cert, &cert_len) || cert_len == 0) return false;
        sha256_hex(cert, cert_len, out_hex);
        return true;
    }
    return false;
}

/* ------------------------------------------------------- pin obfuscation */

#if SENTINEL_HAS_PIN
/*
 * The pin never sits in the binary verbatim: it is XOR-obfuscated with a
 * keystream seeded by SENTINEL_SALT, which changes with every release
 * (versionName/versionCode). A binary patch written against one build therefore
 * does not carry over to the next — the bytes it would overwrite are different.
 */
struct ObfPin { unsigned char b[64]; };

constexpr unsigned char pin_keystream(unsigned salt, int i) {
    unsigned s = salt * 2654435761u + (unsigned)i * 40503u + 0x9e3779b9u;
    s ^= s >> 15;
    s *= 2246822519u;
    s ^= s >> 13;
    return (unsigned char)(s & 0xffu);
}

constexpr ObfPin obfuscate_pin(const char *pin, unsigned salt) {
    ObfPin o{};
    for (int i = 0; i < 64; i++) {
        o.b[i] = (unsigned char)(((unsigned char)pin[i]) ^ pin_keystream(salt, i));
    }
    return o;
}

constexpr ObfPin kObfPin = obfuscate_pin(SENTINEL_PIN_HEX, SENTINEL_SALT);
constexpr ObfPin kObfTestKey = obfuscate_pin(SENTINEL_TEST_KEY_HEX, SENTINEL_SALT);

void deobfuscate(const ObfPin &in, char out[65]) {
    for (int i = 0; i < 64; i++) {
        out[i] = (char)(in.b[i] ^ pin_keystream(SENTINEL_SALT, i));
    }
    out[64] = 0;
}

bool hex_equals(const char a[65], const char b[65]) {
    for (int i = 0; i < 64; i++) {
        char x = a[i], y = b[i];
        if (x >= 'A' && x <= 'F') x = (char)(x - 'A' + 'a');
        if (y >= 'A' && y <= 'F') y = (char)(y - 'A' + 'a');
        if (x != y) return false;
    }
    return true;
}

bool pin_matches(const char hex[65]) {
    char pin[65];
    deobfuscate(kObfPin, pin);
    return hex_equals(hex, pin);
}

/* The committed test key is the report-only tier, never a refusal: same policy
   order as SignerKind.resolve (test key checked before the pin). */
bool test_key_matches(const char hex[65]) {
    char test_key[65];
    deobfuscate(kObfTestKey, test_key);
    return hex_equals(hex, test_key);
}
#endif /* SENTINEL_HAS_PIN */

/* --------------------------------------------------------------- checks */

/* True when the process runs under SENTINEL_APP_PACKAGE (or a ':process' of it). */
bool package_matches(const char *cmdline) {
    const char *expected = SENTINEL_APP_PACKAGE;
    size_t el = strlen(expected);
    if (strncmp(cmdline, expected, el) != 0) return false;
    return cmdline[el] == 0 || cmdline[el] == ':';
}

} /* namespace */

#ifndef SENTINEL_HOST_TEST

namespace {

/* The APK the app is running from: first mapping ending in /base.apk.
   Reads up to 256 KiB of /proc/self/maps — a fixed 4 KiB window could end
   before the base.apk line on a process with many mappings, and a miss here
   would silently turn the signer check into a no-op. */
bool find_apk_path(char *out, size_t cap) {
    int fd = open("/proc/self/maps", O_RDONLY);
    if (fd < 0) return false;
    static const size_t kMaxMaps = 262144;
    char *buf = (char *)malloc(kMaxMaps);
    if (!buf) {
        close(fd);
        return false;
    }
    size_t total = 0;
    while (total < kMaxMaps - 1) {
        ssize_t n = read(fd, buf + total, kMaxMaps - 1 - total);
        if (n <= 0) break;
        total += (size_t)n;
    }
    close(fd);
    buf[total] = 0;

    bool found = false;
    static const char kSuffix[] = "/base.apk";
    const size_t sl = sizeof(kSuffix) - 1;
    char *line = buf;
    while (!found && line && *line) {
        char *eol = strchr(line, '\n');
        if (eol) *eol = 0;
        size_t ll = strlen(line);
        if (ll > sl && strcmp(line + ll - sl, kSuffix) == 0) {
            char *start = strchr(line, '/');
            if (start) {
                size_t len = strlen(start);
                if (len < cap) {
                    memcpy(out, start, len + 1);
                    found = true;
                }
            }
        }
        line = eol ? eol + 1 : nullptr;
    }
    free(buf);
    return found;
}

/*
 * Read the tail of the running APK: EOCD, signing block and central directory
 * all live in the last 128 KiB, so a 100 MB APK costs 128 KiB here, not 100 MB.
 */
bool read_tail(const char *path, unsigned char **out, size_t *out_len, uint64_t *total_out) {
    int fd = open(path, O_RDONLY);
    if (fd < 0) return false;
    off_t size = lseek(fd, 0, SEEK_END);
    if (size <= 0 || size > (off_t)1 << 30) {
        close(fd);
        return false;
    }
    size_t want = (size_t)size < 131072 ? (size_t)size : 131072;
    unsigned char *buf = (unsigned char *)malloc(want);
    if (!buf) {
        close(fd);
        return false;
    }
    if (lseek(fd, (off_t)((size_t)size - want), SEEK_SET) < 0 ||
        read(fd, buf, (ssize_t)want) != (ssize_t)want) {
        free(buf);
        close(fd);
        return false;
    }
    close(fd);
    *out = buf;
    *out_len = want;
    *total_out = (uint64_t)size;
    return true;
}

bool signer_cert_sha256_of_running_apk(char out_hex[65]) {
    char apk_path[256];
    if (!find_apk_path(apk_path, sizeof(apk_path))) return false;

    unsigned char *tail_buf;
    size_t tail_len;
    uint64_t total;
    if (!read_tail(apk_path, &tail_buf, &tail_len, &total)) return false;

    Window w;
    w.p = tail_buf;
    w.n = tail_len;
    w.base = total - tail_len;
    bool ok = apk_signer_cert_sha256(w, out_hex);
    free(tail_buf);
    return ok;
}

/*
 * The verdict. Fail open on every ambiguous outcome (a probe that cannot run is
 * not evidence), fail closed only on a clean mismatch.
 */
bool build_is_authentic() {
    char cmdline[256];
    int fd = open("/proc/self/cmdline", O_RDONLY);
    if (fd >= 0) {
        ssize_t n = read(fd, cmdline, sizeof(cmdline) - 1);
        close(fd);
        if (n > 0) {
            cmdline[n] = 0;
            if (!package_matches(cmdline)) return false;
        }
    }

#if SENTINEL_HAS_PIN
    char hex[65];
    if (signer_cert_sha256_of_running_apk(hex) &&
        !test_key_matches(hex) && !pin_matches(hex)) {
        return false;
    }
#endif
    return true;
}

} /* namespace */

/*
 * Runs during System.loadLibrary, before any Kotlin code of the caller
 * continues. abort() is the refusal — the same crash experience the Kotlin gate
 * produces, at a layer a smali patch cannot reach.
 */
extern "C" JNIEXPORT jint JNI_OnLoad(JavaVM *vm, void *reserved) {
    (void)vm;
    (void)reserved;
    if (!build_is_authentic()) abort();
    return JNI_VERSION_1_6;
}

#else /* SENTINEL_HOST_TEST */

/*
 * Host test driver: parses a fixture APK and reports each check.
 *   argv[1]  fixture apk path
 *   argv[2]  fake /proc/self/cmdline content
 *   argv[3]  "-" or the pin hex to compare against
 * Prints CERT <hex|none>, PIN <match|mismatch|unpinned>, PKG <match|mismatch>
 * and exits 0 when the sentinel would let the build run.
 */
int main(int argc, char **argv) {
    if (argc < 4) return 2;
    unsigned char *buf;
    size_t len;
    {
        FILE *f = fopen(argv[1], "rb");
        if (!f) return 2;
        fseek(f, 0, SEEK_END);
        long sz = ftell(f);
        fseek(f, 0, SEEK_SET);
        buf = (unsigned char *)malloc((size_t)sz);
        bool read_ok = buf && fread(buf, 1, (size_t)sz, f) == (size_t)sz;
        fclose(f);
        if (!read_ok) return 2;
        len = (size_t)sz;
    }

    Window w;
    w.p = buf;
    w.n = len;
    w.base = 0;
    char hex[65] = {0};
    bool have = apk_signer_cert_sha256(w, hex);
    printf("CERT %s\n", have ? hex : "none");

    bool pin_ok = true;
    if (argv[3][0] != '-') {
        if (!have) {
            printf("PIN unparsed\n");
        } else {
#if SENTINEL_HAS_PIN
            /* The real comparison, including the XOR-deobfuscated constants. */
            if (test_key_matches(hex)) {
                printf("PIN test-key\n");
            } else if (pin_matches(hex)) {
                printf("PIN match\n");
            } else {
                pin_ok = false;
                printf("PIN mismatch\n");
            }
#else
            pin_ok = false;
            printf("PIN mismatch\n");
#endif
        }
    } else {
        printf("PIN unpinned\n");
    }

    bool pkg_ok = package_matches(argv[2]);
    printf("PKG %s\n", pkg_ok ? "match" : "mismatch");
    return (pin_ok && pkg_ok) ? 0 : 1;
}

#endif /* SENTINEL_HOST_TEST */
