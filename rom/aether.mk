# Include from your device makefile:
#   $(call inherit-product, vendor/aether/aether.mk)

PRODUCT_PACKAGES += \
    AetherOne \
    default-permissions-aether.xml

# Holographic boot animation
PRODUCT_COPY_FILES += \
    vendor/aether/bootanimation.zip:$(TARGET_COPY_OUT_PRODUCT)/media/bootanimation.zip

# Make sure the TV has speech + TTS engines available (names vary by ROM;
# on GMS builds the Google app provides both).
# PRODUCT_PACKAGES += PicoTts

PRODUCT_PRODUCT_PROPERTIES += \
    ro.aether.version=2.0
