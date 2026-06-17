.PHONY: all rootfs proot android clean

all: rootfs proot android

rootfs:
	sudo ./sandbox-builder/build-rootfs.sh

proot:
	./build-proot.sh

android:
	cd android && ./gradlew assembleDebug

clean:
	rm -f android/app/src/main/assets/sandbox.tar.gz
	rm -f android/app/src/main/assets/proot-arm64
	cd android && ./gradlew clean
