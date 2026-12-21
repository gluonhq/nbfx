<!--

    Licensed to the Apache Software Foundation (ASF) under one
    or more contributor license agreements.  See the NOTICE file
    distributed with this work for additional information
    regarding copyright ownership.  The ASF licenses this file
    to you under the Apache License, Version 2.0 (the
    "License"); you may not use this file except in compliance
    with the License.  You may obtain a copy of the License at

      http://www.apache.org/licenses/LICENSE-2.0

    Unless required by applicable law or agreed to in writing,
    software distributed under the License is distributed on an
    "AS IS" BASIS, WITHOUT WARRANTIES OR CONDITIONS OF ANY
    KIND, either express or implied.  See the License for the
    specific language governing permissions and limitations
    under the License.

    Release notes template. .github/workflows/release-draft.yml fills in the
    @...@ tokens and puts the result on the draft GitHub release.

-->
nbfx @VERSION@ — a pure-JavaFX IDE frontend on the Apache NetBeans runtime.

**This is not a release of the Apache Software Foundation.** nbfx is built on Apache NetBeans
(revision [`@NB_COMMIT@`](https://github.com/apache/netbeans/commit/@NB_COMMIT@)), which is.

**Requirements:** JDK 25. The binary runs on macOS (Apple silicon and Intel), Windows x64 and Linux x64,
and bundles OpenJFX 27 for all four (GPLv2 with the Classpath Exception, see `THIRDPARTY`).

| File | |
|---|---|
| `nbfx-@VERSION@-src.tar.gz` | the source release |
| `nbfx-@VERSION@-bin.zip` | convenience binary (unzip, run `bin/netbeans`, or `bin\netbeans64.exe` on Windows) |
| `*.asc`, `*.sha512` | GPG signature and SHA-512 checksum of each file |

## Highlights

- _Release manager: summarise the release here._

## Known limitations

- No installers; the binary is a platform-independent zip.
- Upgrading over a build with `api.shell` 1.28 or the `platform.workspace` runtime: docking
  request/policy types moved to `api.docking` in `api.shell` 1.29 (binary incompatible), so
  downstream modules must recompile. The runtime module was renamed to `platform.docking`; do a
  clean build (or remove a stale `org-netbeans-modules-nbfx-platform-workspace.jar`) so the old
  module cannot coexist with the renamed one and double-register its service/layer.
- `api.actions` 2.8→2.9 is binary incompatible: `ActionRegistry.createScoped` and
  `CommandsProvider.createScoped` were removed in favour of `ActionRegistry.resolve(id, Lookup)` /
  `Command.forContext(Lookup)`. Downstream modules implementing or overriding `createScoped` must
  recompile after removing those overrides and binding commands through their context lookup.

## Verify

```sh
curl -LO https://raw.githubusercontent.com/@REPOSITORY@/@TAG@/KEYS
gpg --import KEYS
gpg --verify nbfx-@VERSION@-src.tar.gz.asc nbfx-@VERSION@-src.tar.gz
sha512sum -c nbfx-@VERSION@-src.tar.gz.sha512        # macOS: shasum -a 512 -c
```
