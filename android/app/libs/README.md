# libv2ray.aar (Xray core)

This directory holds the **prebuilt** VPN core. The app does not implement any
tunnel or proxy protocol itself; it only drives this library.

| Field | Value |
| --- | --- |
| Upstream | <https://github.com/2dust/AndroidLibXrayLite> |
| Release tag | `v26.11.26` |
| File | `libv2ray.aar` |
| SHA-256 | `7d428665a2c56f6f9beefe3b18e785af1100cc0dc1da39fbfc0691bff7526859` |
| License | LGPL-3.0 (inherited from upstream and Xray-core's MPL-2.0 components) |

Verify after any re-download:

```bash
shasum -a 256 app/libs/libv2ray.aar
```

## Java API actually used

Taken from the AAR itself (not from memory):

```
libv2ray.CoreController(CoreCallbackHandler)
  startLoop(String configContent, int tunFd) throws Exception
  stopLoop() throws Exception
  getIsRunning() : Boolean
libv2ray.CoreCallbackHandler
  long startup()
  long shutdown()
  long onEmitStatus(long code, String message)
```

`startLoop`'s second argument is the TUN file descriptor; the library exposes it
to Xray-core as the `xray.tun.fd` environment variable, which is how the `tun`
inbound receives packets on Android. That is why no separate `tun2socks`
component is needed.

## Licensing note

LGPL-3.0 means you must keep the library replaceable by the end user (dynamic
linking via the AAR is generally accepted) and ship its licence. If Magsin is
distributed on Google Play, review the obligations before release, or build the
core from source and publish the corresponding source.
