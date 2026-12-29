// JNI shim: runs the OpenVPN 3 engine for Apex Location Spoof.
// The engine's tunnel device is one end of a unix socketpair; Kotlin reads and writes raw IP packets on the other end.
#include <jni.h>
#include <sys/socket.h>
#include <unistd.h>
#include <chrono>
#include <condition_variable>
#include <mutex>
#include <string>
#include <thread>
#include "client/ovpncli.hpp"

using namespace openvpn::ClientAPI;

namespace {
JavaVM *g_vm = nullptr;
jclass g_cls = nullptr;
jmethodID g_protect = nullptr;

bool protect_fd(int fd) {
    JNIEnv *env = nullptr;
    if (!g_vm || g_vm->AttachCurrentThread(&env, nullptr) != JNI_OK) return false;
    return env->CallStaticBooleanMethod(g_cls, g_protect, static_cast<jint>(fd)) == JNI_TRUE;
}

class ApexClient : public OpenVPNClient {
  public:
    int app_fd = -1;     // Kotlin side of the packet pipe
    std::string tunnel_ip;
    std::string last_event;
    std::mutex mu;
    std::condition_variable cv;
    bool connected = false;
    bool done = false;

    bool pause_on_connection_timeout() override { return false; }
    void event(const Event &ev) override {
        bool lost = false;
        {
            std::lock_guard<std::mutex> lock(mu);
            if (ev.error) last_event = ev.name + ": " + ev.info;
            if (ev.name == "CONNECTED") connected = true;
            // A reconnect may change the tunnel address, so end the session and let the app report it.
            lost = connected && ev.name == "RECONNECTING";
        }
        cv.notify_all();
        if (lost) stop();
    }
    void acc_event(const AppCustomControlMessageEvent &) override {}
    void log(const LogInfo &) override {}
    void external_pki_cert_request(ExternalPKICertRequest &) override {}
    void external_pki_sign_request(ExternalPKISignRequest &) override {}

    bool socket_protect(openvpn_io::detail::socket_type socket, std::string, bool) override {
        return protect_fd(static_cast<int>(socket));
    }

    bool tun_builder_new() override { return true; }  // the base class says no
    int tun_builder_establish() override {
        int sv[2];
        if (socketpair(AF_UNIX, SOCK_DGRAM, 0, sv) != 0) return -1;
        // Room for bursts: with the small default, fast downloads overflow the pipe and packets are dropped.
        int room = 4 * 1024 * 1024;  // the system caps this at its own maximum
        for (int fd : sv) {
            setsockopt(fd, SOL_SOCKET, SO_SNDBUF, &room, sizeof room);
            setsockopt(fd, SOL_SOCKET, SO_RCVBUF, &room, sizeof room);
        }
        app_fd = sv[0];
        return sv[1];
    }
    bool tun_builder_set_remote_address(const std::string &, bool) override { return true; }
    bool tun_builder_set_session_name(const std::string &) override { return true; }
    bool tun_builder_set_mtu(int) override { return true; }
    bool tun_builder_add_address(const std::string &address, int, const std::string &, bool ipv6, bool) override {
        if (!ipv6 && tunnel_ip.empty()) tunnel_ip = address;
        return true;
    }
    bool tun_builder_add_route(const std::string &, int, int, bool) override { return true; }
    bool tun_builder_reroute_gw(bool, bool, unsigned int) override { return true; }
};

struct Handle {
    ApexClient client;
    std::thread worker;  // connect() only returns when the session ends
    bool bad_profile = false;
    bool fd_adopted = false;
};
}  // namespace

extern "C" {

JNIEXPORT jint JNI_OnLoad(JavaVM *vm, void *) {
    g_vm = vm;
    return JNI_VERSION_1_6;
}

// Caches the Kotlin class used for socket protection. Call once before nativeCreate.
JNIEXPORT void JNICALL Java_com_fitzy_apexcleaner_net_spoof_OvpnEngine_nativeInit(JNIEnv *env, jclass cls) {
    g_cls = static_cast<jclass>(env->NewGlobalRef(cls));
    g_protect = env->GetStaticMethodID(cls, "protectFd", "(I)Z");
}

JNIEXPORT jlong JNICALL Java_com_fitzy_apexcleaner_net_spoof_OvpnEngine_nativeCreate(JNIEnv *env, jclass, jstring profile) {
    const char *text = env->GetStringUTFChars(profile, nullptr);
    auto *h = new Handle();
    Config cfg;
    cfg.content = text;
    cfg.connTimeout = 20;
    env->ReleaseStringUTFChars(profile, text);
    EvalConfig ev = h->client.eval_config(cfg);
    if (ev.error) {
        h->client.last_event = ev.message;
        h->bad_profile = true;
    } else {
        ProvideCreds creds;  // VPN Gate's published public sign-in; some relays require it
        creds.username = "vpn";
        creds.password = "vpn";
        h->client.provide_creds(creds);
    }
    return reinterpret_cast<jlong>(h);
}

// Blocks while connecting. Returns null on success, or a plain error string.
JNIEXPORT jstring JNICALL Java_com_fitzy_apexcleaner_net_spoof_OvpnEngine_nativeConnect(JNIEnv *env, jclass, jlong ptr) {
    auto *h = reinterpret_cast<Handle *>(ptr);
    ApexClient &c = h->client;
    if (h->bad_profile) return env->NewStringUTF(c.last_event.c_str());
    h->worker = std::thread([&c] {
        Status st = c.connect();
        {
            std::lock_guard<std::mutex> lock(c.mu);
            if (st.error) c.last_event = st.message.empty() ? st.status : st.message;
            c.done = true;
        }
        if (c.app_fd >= 0) shutdown(c.app_fd, SHUT_RDWR);  // wakes the Kotlin reader
        c.cv.notify_all();
        if (g_vm) g_vm->DetachCurrentThread();  // attached by protect_fd
    });
    std::unique_lock<std::mutex> lock(c.mu);
    c.cv.wait_for(lock, std::chrono::seconds(30), [&c] { return c.connected || c.done; });
    if (c.connected && !c.done) return nullptr;
    return env->NewStringUTF(c.last_event.empty() ? "Relay did not answer in time" : c.last_event.c_str());
}

JNIEXPORT jint JNICALL Java_com_fitzy_apexcleaner_net_spoof_OvpnEngine_nativeAppFd(JNIEnv *, jclass, jlong ptr) {
    auto *h = reinterpret_cast<Handle *>(ptr);
    h->fd_adopted = true;
    return h->client.app_fd;
}

JNIEXPORT jstring JNICALL Java_com_fitzy_apexcleaner_net_spoof_OvpnEngine_nativeTunnelIp(JNIEnv *env, jclass, jlong ptr) {
    return env->NewStringUTF(reinterpret_cast<Handle *>(ptr)->client.tunnel_ip.c_str());
}

JNIEXPORT void JNICALL Java_com_fitzy_apexcleaner_net_spoof_OvpnEngine_nativeStop(JNIEnv *, jclass, jlong ptr) {
    reinterpret_cast<Handle *>(ptr)->client.stop();
}

JNIEXPORT void JNICALL Java_com_fitzy_apexcleaner_net_spoof_OvpnEngine_nativeDestroy(JNIEnv *, jclass, jlong ptr) {
    auto *h = reinterpret_cast<Handle *>(ptr);
    if (h->worker.joinable()) {
        h->client.stop();
        h->worker.join();
    }
    if (!h->fd_adopted && h->client.app_fd >= 0) close(h->client.app_fd);
    delete h;
}

}  // extern "C"
