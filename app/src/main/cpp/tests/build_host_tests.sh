#!/bin/bash
# Build & run the core engine tests on the host (no GL, no Android needed)
set -e
cd "$(dirname "$0")/.."
BUILD=tests/build
mkdir -p $BUILD/draco_obj
NPROC=$(nproc 2>/dev/null || echo 4)

# 1) draco (decode-capable static objects) — skip tests/tools
if [ ! -f $BUILD/draco_obj/.done ]; then
  find third_party/draco/src/draco -name '*.cc' ! -name '*_test.cc' ! -path '*/tools/*' \
       ! -path '*/javascript/*' ! -path '*/unity/*' ! -name '*test*' -print0 \
    | xargs -0 -P "$NPROC" -I{} bash -c '
        src="$1"
        out="tests/build/draco_obj/${src//\//_}"
        out="${out%.cc}.o"
        if ! g++ -std=c++17 -O0 -w -c "$src" -I third_party/draco/src -I tests/gen -o "$out"; then
          echo "DRACO COMPILE FAIL: $src"
          exit 1
        fi
      ' _ {}
  touch $BUILD/draco_obj/.done
fi

# 2) engine core + tests
g++ -std=c++17 -O1 -g -Wall -Wextra -Wno-unused-parameter -DRAKAN_HAS_DRACO \
  -I third_party/draco/src -I tests/gen \
  core/mini_json.cpp core/glb_loader.cpp core/animator.cpp core/ik.cpp core/physics.cpp core/engine.cpp \
  tests/host_tests.cpp $BUILD/draco_obj/*.o \
  -o $BUILD/host_tests -lm -lpthread

# 3) run against the bundled assets
ASSETS=../assets/studio3d/assets/models
./$BUILD/host_tests "$ASSETS"
