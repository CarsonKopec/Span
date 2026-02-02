#include "dev_span_sender_capture_DxgiNvencCapture.h"

#include <windows.h>
#include <d3d11.h>
#include <dxgi1_2.h>
#include <wrl/client.h>
#include <vector>
#include <iostream>
#include <algorithm>

#include <nvEncodeAPI.h>

using Microsoft::WRL::ComPtr;

// ============================================================
// Global state
// ============================================================

static NV_ENCODE_API_FUNCTION_LIST nvencFuncs = { NV_ENCODE_API_FUNCTION_LIST_VER };

struct CaptureContext {
    ComPtr<ID3D11Device> device;
    ComPtr<ID3D11DeviceContext> context;
    ComPtr<IDXGIOutputDuplication> duplication;

    void* nvEncoder = nullptr;
    NV_ENC_INITIALIZE_PARAMS initParams{};
    NV_ENC_CONFIG encodeConfig{};
    NV_ENC_OUTPUT_PTR bitstreamBuffer = nullptr;

    int width = 0;
    int height = 0;
    
    std::vector<uint8_t> spsPpsHeaders;
    bool firstFrame = true;
    ComPtr<ID3D11Texture2D> stagingTexture;
    std::vector<uint8_t> cursorShapeBuffer;
    int cursorWidth = 0;
    int cursorHeight = 0;
};

static CaptureContext g_ctx;

// ============================================================
// DXGI INIT
// ============================================================

static bool initDXGI(int screenIndex) {
    D3D_FEATURE_LEVEL fl;
    if (FAILED(D3D11CreateDevice(
        nullptr,
        D3D_DRIVER_TYPE_HARDWARE,
        nullptr,
        0,
        nullptr,
        0,
        D3D11_SDK_VERSION,
        &g_ctx.device,
        &fl,
        &g_ctx.context))) {
        std::cerr << "D3D11CreateDevice failed\n";
        return false;
    }

    ComPtr<IDXGIDevice> dxgiDevice;
    g_ctx.device.As(&dxgiDevice);

    ComPtr<IDXGIAdapter> adapter;
    dxgiDevice->GetAdapter(&adapter);

    ComPtr<IDXGIOutput> output;
    if (FAILED(adapter->EnumOutputs(screenIndex, &output))) {
        std::cerr << "EnumOutputs failed\n";
        return false;
    }

    ComPtr<IDXGIOutput1> output1;
    output.As(&output1);

    if (FAILED(output1->DuplicateOutput(
        g_ctx.device.Get(),
        &g_ctx.duplication))) {
        std::cerr << "DuplicateOutput failed\n";
        return false;
    }

    std::cout << "DXGI initialized\n";
    return true;
}

// ============================================================
// NVENC INIT
// ============================================================

bool initNVENC(int width, int height, int fps) {
    g_ctx.width = width;
    g_ctx.height = height;
    nvencFuncs.version = NV_ENCODE_API_FUNCTION_LIST_VER;
    if (NvEncodeAPICreateInstance(&nvencFuncs) != NV_ENC_SUCCESS) {
        std::cerr << "NvEncodeAPICreateInstance failed\n";
        return false;
    }

    NV_ENC_OPEN_ENCODE_SESSION_EX_PARAMS openParams = {};
    openParams.version = NV_ENC_OPEN_ENCODE_SESSION_EX_PARAMS_VER;
    openParams.device = g_ctx.device.Get();
    openParams.deviceType = NV_ENC_DEVICE_TYPE_DIRECTX;
    openParams.apiVersion = NVENCAPI_VERSION;

    if (nvencFuncs.nvEncOpenEncodeSessionEx(&openParams, &g_ctx.nvEncoder) != NV_ENC_SUCCESS) {
        std::cerr << "nvEncOpenEncodeSessionEx failed\n";
        return false;
    }

    g_ctx.encodeConfig = {};
    g_ctx.encodeConfig.version = NV_ENC_CONFIG_VER;
    g_ctx.encodeConfig.profileGUID = NV_ENC_H264_PROFILE_BASELINE_GUID;
    g_ctx.encodeConfig.gopLength = NVENC_INFINITE_GOPLENGTH;
    g_ctx.encodeConfig.frameIntervalP = 1;
    g_ctx.encodeConfig.frameFieldMode = NV_ENC_PARAMS_FRAME_FIELD_MODE_FRAME;
    g_ctx.encodeConfig.mvPrecision = NV_ENC_MV_PRECISION_DEFAULT;
    
    g_ctx.encodeConfig.rcParams.rateControlMode = NV_ENC_PARAMS_RC_CBR;
    g_ctx.encodeConfig.rcParams.averageBitRate = 5000000;
    g_ctx.encodeConfig.rcParams.maxBitRate = 5000000;
    g_ctx.encodeConfig.rcParams.vbvBufferSize = 5000000 / fps;
    g_ctx.encodeConfig.rcParams.vbvInitialDelay = 5000000 / fps;

    g_ctx.encodeConfig.encodeCodecConfig.h264Config.idrPeriod = NVENC_INFINITE_GOPLENGTH;
    g_ctx.encodeConfig.encodeCodecConfig.h264Config.chromaFormatIDC = 1;
    g_ctx.encodeConfig.encodeCodecConfig.h264Config.maxNumRefFrames = 0;

    g_ctx.initParams = {};
    g_ctx.initParams.version = NV_ENC_INITIALIZE_PARAMS_VER;
    g_ctx.initParams.encodeGUID = NV_ENC_CODEC_H264_GUID;
    g_ctx.initParams.presetGUID = GUID_NULL;
    g_ctx.initParams.encodeWidth = width;
    g_ctx.initParams.encodeHeight = height;
    g_ctx.initParams.darWidth = width;
    g_ctx.initParams.darHeight = height;
    g_ctx.initParams.frameRateNum = fps;
    g_ctx.initParams.frameRateDen = 1;
    g_ctx.initParams.enablePTD = 1;
    g_ctx.initParams.encodeConfig = &g_ctx.encodeConfig;

    if (nvencFuncs.nvEncInitializeEncoder(g_ctx.nvEncoder, &g_ctx.initParams) != NV_ENC_SUCCESS) {
        std::cerr << "nvEncInitializeEncoder failed\n";
        return false;
    }

    uint32_t spsPpsSize = 0;
    NV_ENC_SEQUENCE_PARAM_PAYLOAD spsPpsPayload = {};
    spsPpsPayload.version = NV_ENC_SEQUENCE_PARAM_PAYLOAD_VER;
    spsPpsPayload.spsId = 0;
    spsPpsPayload.ppsId = 0;
    spsPpsPayload.inBufferSize = 1024;
    spsPpsPayload.outSPSPPSPayloadSize = &spsPpsSize;

    std::vector<uint8_t> spsPpsBuffer(1024);
    spsPpsPayload.spsppsBuffer = spsPpsBuffer.data();

    if (nvencFuncs.nvEncGetSequenceParams(g_ctx.nvEncoder, &spsPpsPayload) == NV_ENC_SUCCESS) {
        g_ctx.spsPpsHeaders.assign(
            spsPpsBuffer.data(), 
            spsPpsBuffer.data() + spsPpsSize
        );
        std::cout << "Got SPS/PPS headers, size: " << spsPpsSize << "\n";
        
        std::cout << "Header bytes: ";
        size_t printSize = (g_ctx.spsPpsHeaders.size() < 20) ? g_ctx.spsPpsHeaders.size() : 20;
        for (size_t i = 0; i < printSize; i++) {
            printf("%02X ", g_ctx.spsPpsHeaders[i]);
        }
        std::cout << "\n";
    } else {
        std::cerr << "Failed to get SPS/PPS headers\n";
    }

    NV_ENC_CREATE_BITSTREAM_BUFFER createBitstream = {};
    createBitstream.version = NV_ENC_CREATE_BITSTREAM_BUFFER_VER;

    if (nvencFuncs.nvEncCreateBitstreamBuffer(g_ctx.nvEncoder, &createBitstream) != NV_ENC_SUCCESS) {
        std::cerr << "nvEncCreateBitstreamBuffer failed\n";
        return false;
    }

    g_ctx.bitstreamBuffer = createBitstream.bitstreamBuffer;

    std::cout << "NVENC initialized successfully\n";
    return true;
}

static void drawCursor(ID3D11Texture2D* texture, const DXGI_OUTDUPL_FRAME_INFO& info, 
                       const DXGI_OUTDUPL_POINTER_SHAPE_INFO& shapeInfo, 
                       const std::vector<uint8_t>& shapeBuffer) {
    
    if (!info.LastMouseUpdateTime.QuadPart) return;
    if (!info.PointerPosition.Visible) return;
    
    int cursorX = info.PointerPosition.Position.x;
    int cursorY = info.PointerPosition.Position.y;
    
    if (!g_ctx.stagingTexture) {
        D3D11_TEXTURE2D_DESC desc;
        texture->GetDesc(&desc);
        desc.Usage = D3D11_USAGE_STAGING;
        desc.BindFlags = 0;
        desc.CPUAccessFlags = D3D11_CPU_ACCESS_READ | D3D11_CPU_ACCESS_WRITE;
        desc.MiscFlags = 0;
        g_ctx.device->CreateTexture2D(&desc, nullptr, &g_ctx.stagingTexture);
    }
    
    g_ctx.context->CopyResource(g_ctx.stagingTexture.Get(), texture);
    
    D3D11_MAPPED_SUBRESOURCE mapped;
    if (SUCCEEDED(g_ctx.context->Map(g_ctx.stagingTexture.Get(), 0, D3D11_MAP_READ_WRITE, 0, &mapped))) {
        uint8_t* pixels = (uint8_t*)mapped.pData;
        
        for (int y = 0; y < shapeInfo.Height && (cursorY + y) < g_ctx.height; y++) {
            for (int x = 0; x < shapeInfo.Width && (cursorX + x) < g_ctx.width; x++) {
                int screenX = cursorX + x;
                int screenY = cursorY + y;
                
                if (screenX >= 0 && screenY >= 0 && screenX < g_ctx.width && screenY < g_ctx.height) {
                    int cursorIdx = (y * shapeInfo.Pitch) + (x * 4);
                    int screenIdx = (screenY * mapped.RowPitch) + (screenX * 4);
                    
                    if (cursorIdx + 3 < shapeBuffer.size()) {
                        uint8_t alpha = shapeBuffer[cursorIdx + 3];
                        if (alpha > 0) {
                            pixels[screenIdx + 0] = shapeBuffer[cursorIdx + 0]; // B
                            pixels[screenIdx + 1] = shapeBuffer[cursorIdx + 1]; // G
                            pixels[screenIdx + 2] = shapeBuffer[cursorIdx + 2]; // R
                            pixels[screenIdx + 3] = 255; // A
                        }
                    }
                }
            }
        }
        
        g_ctx.context->Unmap(g_ctx.stagingTexture.Get(), 0);
        g_ctx.context->CopyResource(texture, g_ctx.stagingTexture.Get());
    }
}

// ============================================================
// CAPTURE + ENCODE
// ============================================================

static std::vector<uint8_t> captureFrameNVENC() {
    std::vector<uint8_t> out;

    DXGI_OUTDUPL_FRAME_INFO info{};
    ComPtr<IDXGIResource> resource;

    HRESULT hr = g_ctx.duplication->AcquireNextFrame(
        500, &info, &resource);

    if (hr == DXGI_ERROR_WAIT_TIMEOUT)
        return out;

    if (FAILED(hr))
        return out;

    ComPtr<ID3D11Texture2D> tex;
    resource.As(&tex);

    if (info.PointerShapeBufferSize > 0) {
        g_ctx.cursorShapeBuffer.resize(info.PointerShapeBufferSize);
        DXGI_OUTDUPL_POINTER_SHAPE_INFO shapeInfo{};
        UINT bufferSizeRequired;
        
        hr = g_ctx.duplication->GetFramePointerShape(
            info.PointerShapeBufferSize,
            g_ctx.cursorShapeBuffer.data(),
            &bufferSizeRequired,
            &shapeInfo);
            
        if (SUCCEEDED(hr)) {
            g_ctx.cursorWidth = shapeInfo.Width;
            g_ctx.cursorHeight = shapeInfo.Height;
        }
    }
    
    if (info.PointerPosition.Visible && !g_ctx.cursorShapeBuffer.empty()) {
        DXGI_OUTDUPL_POINTER_SHAPE_INFO shapeInfo{};
        shapeInfo.Width = g_ctx.cursorWidth;
        shapeInfo.Height = g_ctx.cursorHeight;
        shapeInfo.Pitch = g_ctx.cursorWidth * 4;
        shapeInfo.Type = DXGI_OUTDUPL_POINTER_SHAPE_TYPE_COLOR;
        
        drawCursor(tex.Get(), info, shapeInfo, g_ctx.cursorShapeBuffer);
    }

    NV_ENC_REGISTER_RESOURCE reg{};
    reg.version = NV_ENC_REGISTER_RESOURCE_VER;
    reg.resourceType = NV_ENC_INPUT_RESOURCE_TYPE_DIRECTX;
    reg.resourceToRegister = tex.Get();
    reg.width = g_ctx.width;
    reg.height = g_ctx.height;
    reg.bufferFormat = NV_ENC_BUFFER_FORMAT_ARGB;
    reg.bufferUsage = NV_ENC_INPUT_IMAGE;

    if (nvencFuncs.nvEncRegisterResource(g_ctx.nvEncoder, &reg) != NV_ENC_SUCCESS)
        goto cleanup;

    NV_ENC_MAP_INPUT_RESOURCE map{};
    map.version = NV_ENC_MAP_INPUT_RESOURCE_VER;
    map.registeredResource = reg.registeredResource;

    if (nvencFuncs.nvEncMapInputResource(g_ctx.nvEncoder, &map) != NV_ENC_SUCCESS)
        goto cleanup_reg;

    NV_ENC_PIC_PARAMS pic{};
    pic.version = NV_ENC_PIC_PARAMS_VER;
    pic.inputBuffer = map.mappedResource;
    pic.bufferFmt = NV_ENC_BUFFER_FORMAT_ARGB;
    pic.inputWidth = g_ctx.width;
    pic.inputHeight = g_ctx.height;
    pic.outputBitstream = g_ctx.bitstreamBuffer;
    pic.pictureStruct = NV_ENC_PIC_STRUCT_FRAME;

    if (nvencFuncs.nvEncEncodePicture(g_ctx.nvEncoder, &pic) != NV_ENC_SUCCESS)
        goto cleanup_map;

    NV_ENC_LOCK_BITSTREAM lock{};
    lock.version = NV_ENC_LOCK_BITSTREAM_VER;
    lock.outputBitstream = g_ctx.bitstreamBuffer;

    if (nvencFuncs.nvEncLockBitstream(g_ctx.nvEncoder, &lock) == NV_ENC_SUCCESS) {
        if (g_ctx.firstFrame && !g_ctx.spsPpsHeaders.empty()) {
            out.insert(out.end(), g_ctx.spsPpsHeaders.begin(), g_ctx.spsPpsHeaders.end());
            g_ctx.firstFrame = false;
            std::cout << "Sent SPS/PPS headers (" << g_ctx.spsPpsHeaders.size() 
                    << " bytes) with first frame\n";
        }
        
        size_t frameSize = lock.bitstreamSizeInBytes;
        out.insert(out.end(),
            (uint8_t*)lock.bitstreamBufferPtr,
            (uint8_t*)lock.bitstreamBufferPtr + frameSize);
        
        if (g_ctx.firstFrame == false && out.size() > 0) {
            std::cout << "First complete frame size: " << out.size() << " bytes\n";
        }
        
        nvencFuncs.nvEncUnlockBitstream(g_ctx.nvEncoder, g_ctx.bitstreamBuffer);
    }

cleanup_map:
    nvencFuncs.nvEncUnmapInputResource(g_ctx.nvEncoder, map.mappedResource);

cleanup_reg:
    nvencFuncs.nvEncUnregisterResource(g_ctx.nvEncoder, reg.registeredResource);

cleanup:
    g_ctx.duplication->ReleaseFrame();
    return out;
}

// ============================================================
// JNI
// ============================================================

JNIEXPORT jboolean JNICALL
Java_dev_span_sender_capture_DxgiNvencCapture_init(
    JNIEnv*, jobject, jint screen, jint w, jint h, jint fps) {
    return (initDXGI(screen) && initNVENC(w, h, fps)) ? JNI_TRUE : JNI_FALSE;
}

JNIEXPORT jbyteArray JNICALL
Java_dev_span_sender_capture_DxgiNvencCapture_captureFrame(
    JNIEnv* env, jobject) {

    auto data = captureFrameNVENC();
    jbyteArray arr = env->NewByteArray((jsize)data.size());
    if (!data.empty())
        env->SetByteArrayRegion(arr, 0, data.size(),
            reinterpret_cast<jbyte*>(data.data()));
    return arr;
}

JNIEXPORT void JNICALL
Java_dev_span_sender_capture_DxgiNvencCapture_shutdown(
    JNIEnv*, jobject) {

    if (g_ctx.bitstreamBuffer) {
        nvencFuncs.nvEncDestroyBitstreamBuffer(g_ctx.nvEncoder, g_ctx.bitstreamBuffer);
        g_ctx.bitstreamBuffer = nullptr;
    }

    if (g_ctx.nvEncoder) {
        nvencFuncs.nvEncDestroyEncoder(g_ctx.nvEncoder);
        g_ctx.nvEncoder = nullptr;
    }

    g_ctx.duplication.Reset();
    g_ctx.context.Reset();
    g_ctx.device.Reset();
    
    g_ctx.spsPpsHeaders.clear();
    g_ctx.firstFrame = true;
}