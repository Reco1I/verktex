#pragma once

#include "vk_platform.h"

#include <atomic>
#include <cstdint>
#include <deque>
#include <functional>
#include <mutex>
#include <string>
#include <vector>

namespace verktex {

// Frames the CPU may record ahead of the GPU. Each has its own command buffer, ring and staging,
// which are only rewritten once the frame's fence says the GPU is done with them.
constexpr uint32_t FRAMES_IN_FLIGHT = 2;

// The per-frame buffer holding the frame's vertex, instance and uniform data, written by Kotlin
// through a direct ByteBuffer. See VKFrameRing.
constexpr VkDeviceSize RING_SIZE = 4 * 1024 * 1024;

// The size of the dynamic uniform buffer descriptors. Every uniform block must fit in it.
constexpr VkDeviceSize UNIFORM_RANGE = 256;

// The smallest staging chunk for texture uploads, larger uploads get a chunk of their size.
constexpr VkDeviceSize STAGING_CHUNK_SIZE = 4 * 1024 * 1024;

// The opcodes of the command stream Kotlin encodes, see VKCommandEncoder.
enum Opcode : int32_t {
    // pipelineLow, pipelineHigh, scissorX, scissorY, scissorWidth, scissorHeight,
    // vertexOffset, count, vertexUniformsOffset, fragmentUniformsOffset, textureLow, textureHigh,
    // instanceOffset, instanceCount, indexed
    // count is vertices, or quads when indexed. A texture of 0 binds the white texture.
    OP_DRAW = 1,
    OP_DRAW_INTS = 15,

    // Clears the depth buffer.
    OP_CLEAR_DEPTH = 2,

    // textureLow, textureHigh: copies what was drawn so far into the texture, top-left origin.
    OP_CAPTURE = 3,
    OP_CAPTURE_INTS = 2,

    // red, green, blue, alpha as float bits: the color the frame is cleared to, premultiplied. Black without it.
    OP_CLEAR_COLOR = 4,
    OP_CLEAR_COLOR_INTS = 4,

    // depth as float bits: the one every fragment has from here on, or the shader's when negative, as at the
    // start of each render pass.
    OP_DEPTH = 5,
    OP_DEPTH_INTS = 1,
};

// A sampler converting the YCbCr frames of a video format to RGB, and the layouts using it: the
// conversion must be an immutable sampler of the descriptor set layout, so pipelines sampling these
// frames have a layout of their own.
struct YcbcrSampler {
    uint64_t externalFormat = 0;
    VkFormat format = VK_FORMAT_UNDEFINED;
    VkSamplerYcbcrModelConversion model{};
    VkSamplerYcbcrRange range{};
    VkComponentMapping components{};
    VkChromaLocation xChromaOffset{};
    VkChromaLocation yChromaOffset{};

    VkSamplerYcbcrConversion conversion = VK_NULL_HANDLE;
    VkSampler sampler = VK_NULL_HANDLE;
    VkDescriptorSetLayout setLayout = VK_NULL_HANDLE;
    VkPipelineLayout pipelineLayout = VK_NULL_HANDLE;
    VkDescriptorPool pool = VK_NULL_HANDLE;
};

struct Texture {
    VkImage image = VK_NULL_HANDLE;
    VkDeviceMemory memory = VK_NULL_HANDLE;
    VkImageView view = VK_NULL_HANDLE;
    VkDescriptorPool descriptorPool = VK_NULL_HANDLE;
    VkDescriptorSet descriptorSet = VK_NULL_HANDLE;
    uint32_t width = 0;
    uint32_t height = 0;

    // Set for a video frame imported from a hardware buffer.
    YcbcrSampler *ycbcr = nullptr;
};

struct Buffer {
    VkBuffer buffer = VK_NULL_HANDLE;
    VkDeviceMemory memory = VK_NULL_HANDLE;
    void *mapped = nullptr;
    VkDeviceSize size = 0;
};

struct Attachment {
    VkImage image = VK_NULL_HANDLE;
    VkDeviceMemory memory = VK_NULL_HANDLE;
    VkImageView view = VK_NULL_HANDLE;
};

struct StagingChunk {
    Buffer buffer;
    VkDeviceSize used = 0;
};

enum class TextureOperationKind {
    // A new texture is cleared to transparent, as it's sampled before any upload.
    Clear,
    // A copy from staging.
    Upload,
    // A video frame is acquired from its producer (the foreign queue family).
    AcquireExternal,
};

// A texture operation recorded before the frame's render pass.
struct TextureOperation {
    Texture *texture;
    TextureOperationKind kind;
    VkBuffer source;
    VkDeviceSize sourceOffset;
    int32_t x, y, width, height;
};

struct Frame {
    VkCommandPool commandPool = VK_NULL_HANDLE;
    VkCommandBuffer commandBuffer = VK_NULL_HANDLE;
    VkFence fence = VK_NULL_HANDLE;
    VkSemaphore imageAvailable = VK_NULL_HANDLE;

    Buffer ring;
    VkDescriptorSet uniformSet = VK_NULL_HANDLE;

    std::vector<StagingChunk> staging;

    // The submission this slot last made, complete once its fence is signaled.
    uint64_t submission = 0;
    bool timestampsWritten = false;
};

class Context {
public:
    // Creates the instance, device and per-frame resources, with the instance extensions the
    // platform's surfaces need. Frames are drawn with requestedSamples per pixel, or the most below them
    // the device can, and resolved to the window's images. On failure, error says why and the context must be destroyed.
    bool initialize(bool enableValidation, uint32_t requestedSamples, const std::vector<const char *> &surfaceExtensions, std::string &error);
    void destroy();

    // Replaces the surface rendered to, VK_NULL_HANDLE to release it. Takes ownership of the surface,
    // created from this context's instance. Returns 1 when the render passes were recreated (pipelines
    // must be recreated), 0 otherwise, or -1 on failure.
    int setSurface(VkSurfaceKHR surface, std::string &error);

    // The samples per pixel frames are drawn with, 1 without multisampling.
    uint32_t sampleCount() const { return static_cast<uint32_t>(samples); }

    VkInstance instanceHandle() const { return instance; }

#ifdef VK_USE_PLATFORM_ANDROID_KHR
    // Replaces the window rendered to, null to release it, see setSurface. Takes ownership of the
    // window reference.
    int setWindow(ANativeWindow *window, std::string &error);
#endif

    // Waits for the next frame's resources and acquires a swapchain image of the given size,
    // (re)creating the swapchain if needed. Returns the frame index, or -1 to skip the frame.
    int acquireFrame(uint32_t width, uint32_t height);

    // Records the frame's texture operations and the command stream and submits it.
    void submit(const int32_t *commands, int32_t count);

    // Presents the submitted frame. Apart from submit as it may wait for the display (vsync), like
    // eglSwapBuffers, which isn't part of the time spent submitting.
    void present();

    // Whether presenting waits for the display (FIFO), as it does by default. Off, the swapchain
    // presents as soon as it can (MAILBOX, then IMMEDIATE). Applies from the next frame.
    void setVsync(bool enabled);

    // Whether the window's surface can present with MAILBOX, which replaces the queued frame with a newer
    // one without tearing: low latency vsync needs it. False until a swapchain was made. Any thread.
    bool supportsMailbox() const { return mailboxSupported.load(); }

    // Copies the submitted frame, before it's presented, into pixels as RGBA rows from the top, which
    // must hold width * height * 4 bytes. Waits for the GPU, it's meant for screenshots. False when
    // the frame has another size, there's none, or the window's images can't be copied.
    bool readPixels(uint8_t *pixels, uint32_t width, uint32_t height);

    // Milliseconds the GPU took for the last measured frame, -1 when unknown.
    float gpuTime() const { return lastGpuTime; }

    // Frames submitted so far, and how many of them the GPU completed.
    uint64_t submissionCount();
    uint64_t completedSubmissionCount();

    VkShaderModule createShaderModule(const uint32_t *code, size_t size);

    // Adds the pipelines of data, what pipelineCacheData() gave on an earlier run, to the pipeline
    // cache. The driver ignores data of another device or driver version.
    void loadPipelineCache(const void *data, size_t size);

    // The pipeline cache's data, to save and load on the next run.
    std::vector<uint8_t> pipelineCacheData();
    void destroyShaderModule(VkShaderModule module);

    // vertexInput: bindingCount, (stride, inputRate) per binding, attributeCount,
    // (location, binding, format, offset) per attribute. blend: the 4 VkBlendFactors.
    // depth: test enabled, write enabled, VkCompareOp. ycbcr: the sampler of the video frames the
    // pipeline samples, null otherwise.
    VkPipeline createPipeline(VkShaderModule vertex, VkShaderModule fragment,
                              const int32_t *vertexInput, int32_t vertexInputCount,
                              const int32_t *blend, const int32_t *depth, YcbcrSampler *ycbcr);
    void destroyPipeline(VkPipeline pipeline);

    // Textures may be created and destroyed from any thread, destruction waits for the GPU.
    Texture *createTexture(uint32_t width, uint32_t height);
    void uploadTexture(Texture *texture, int32_t x, int32_t y, int32_t width, int32_t height,
                       const void *pixels, size_t size);
    void destroyTexture(Texture *texture);

    // Whether video frames can be imported, see importHardwareBuffer.
    bool supportsExternalTextures() const { return externalSupported; }

#ifdef VK_USE_PLATFORM_ANDROID_KHR
    // Imports a video frame as a texture, acquired from its producer before the next frame draws.
    // Destroy it with destroyTexture once it's replaced. Null when it can't be imported.
    Texture *importHardwareBuffer(AHardwareBuffer *buffer);
#endif

    void *ringMemory(uint32_t frameIndex) const { return frames[frameIndex].ring.mapped; }

    const VkPhysicalDeviceProperties &properties() const { return physicalProperties; }

private:
    bool createDeviceObjects(uint32_t requestedSamples, std::string &error);
    bool createFrames(std::string &error);
    bool createRenderPasses();
    void destroyRenderPasses();
    bool createSwapchain(uint32_t width, uint32_t height);
    void destroySwapchain(bool keepHandle);
    bool isMultisampled() const { return samples != VK_SAMPLE_COUNT_1_BIT; }

    // An image of the swapchain's size frames are drawn to, with the frame's samples.
    bool createAttachment(VkFormat format, VkImageUsageFlags usage, VkImageAspectFlags aspect, Attachment &attachment);
    void destroyAttachment(Attachment &attachment);

    // The depth image, and the multisampled color one when there is.
    bool createAttachments();
    void destroyAttachments();

    bool createBuffer(VkDeviceSize size, VkBufferUsageFlags usage, Buffer &buffer);
    void destroyBuffer(Buffer &buffer);
    uint32_t findMemoryType(uint32_t typeBits, VkMemoryPropertyFlags properties) const;
    VkDescriptorSet allocateTextureSet(VkDescriptorPool &pool);
    bool ensureQuadIndices(uint32_t quads);

    // Waits for the current slot's previous use and resets it, once per frame. Uploads may come
    // before the frame is acquired, they open it as well.
    void openSlot();
    void collectGarbage(uint64_t completedSubmission);
    void deferDestroy(std::function<void()> destroy);

#ifdef VK_USE_PLATFORM_ANDROID_KHR
    YcbcrSampler *ycbcrSamplerFor(const VkAndroidHardwareBufferFormatPropertiesANDROID &format);
#endif
    void recordTextureOperations(VkCommandBuffer cmd);
    void beginRenderPass(VkCommandBuffer cmd, bool load, bool continues);

    // The viewport, with the depth range the fragments' depth is mapped to.
    void setViewport(VkCommandBuffer cmd, float minDepth, float maxDepth);

    // The color the frame being submitted is cleared to, see OP_CLEAR_COLOR.
    float frameClearColor[4] = {0.0f, 0.0f, 0.0f, 1.0f};
    void recordCapture(VkCommandBuffer cmd, Texture *texture);

    // Guards everything, textures can be created and released from threads other than the draw one.
    std::recursive_mutex mutex;

    VkInstance instance = VK_NULL_HANDLE;
    uint32_t instanceApiVersion = VK_API_VERSION_1_0;
    VkDebugUtilsMessengerEXT messenger = VK_NULL_HANDLE;

    VkPhysicalDevice physical = VK_NULL_HANDLE;
    VkPhysicalDeviceProperties physicalProperties{};
    VkPhysicalDeviceMemoryProperties memoryProperties{};
    VkDevice device = VK_NULL_HANDLE;
    uint32_t queueFamily = 0;
    VkQueue queue = VK_NULL_HANDLE;

    VkDescriptorSetLayout uniformSetLayout = VK_NULL_HANDLE;
    VkDescriptorSetLayout samplerSetLayout = VK_NULL_HANDLE;
    VkPipelineLayout pipelineLayout = VK_NULL_HANDLE;
    VkDescriptorPool uniformPool = VK_NULL_HANDLE;
    std::vector<VkDescriptorPool> texturePools;
    VkPipelineCache pipelineCache = VK_NULL_HANDLE;
    VkSampler sampler = VK_NULL_HANDLE;

    Texture *whiteTexture = nullptr;
    Buffer quadIndices;
    uint32_t quadCapacity = 0;

    VkQueryPool timestamps = VK_NULL_HANDLE;
    float lastGpuTime = -1.0f;

    // Video frames, see importHardwareBuffer. Only Android imports them.
    bool externalSupported = false;
    std::vector<YcbcrSampler *> ycbcrSamplers;
#ifdef VK_USE_PLATFORM_ANDROID_KHR
    PFN_vkGetAndroidHardwareBufferPropertiesANDROID getHardwareBufferProperties = nullptr;
#endif
    PFN_vkCreateSamplerYcbcrConversion createSamplerYcbcrConversion = nullptr;
    PFN_vkDestroySamplerYcbcrConversion destroySamplerYcbcrConversion = nullptr;

    Frame frames[FRAMES_IN_FLIGHT];
    uint32_t frameIndex = 0;
    bool slotOpen = false;
    uint64_t submissions = 0;
    uint64_t completedSubmissions = 0;

    std::vector<TextureOperation> textureOperations;
    std::deque<std::pair<uint64_t, std::function<void()>>> garbage;

#ifdef VK_USE_PLATFORM_ANDROID_KHR
    ANativeWindow *window = nullptr;
#endif
    VkSurfaceKHR surface = VK_NULL_HANDLE;
    VkFormat surfaceFormat = VK_FORMAT_UNDEFINED;
    VkFormat depthFormat = VK_FORMAT_UNDEFINED;
    bool canCapture = false;

    VkSampleCountFlagBits samples = VK_SAMPLE_COUNT_1_BIT;

    // [load][continues]: the first pass of a frame clears, the ones after a capture load. Depth and the
    // multisampled color are only stored when a later pass of the frame loads them.
    VkRenderPass renderPasses[2][2]{};

    VkSwapchainKHR swapchain = VK_NULL_HANDLE;
    VkExtent2D extent{};
    uint32_t requestedWidth = 0;
    uint32_t requestedHeight = 0;
    bool swapchainOutdated = false;
    bool vsync = true;
    std::atomic<bool> mailboxSupported{false};
    std::vector<VkImage> images;
    std::vector<VkImageView> imageViews;
    std::vector<VkFramebuffer> framebuffers;
    // One per image: a semaphore is only reused once the present that waited on it is done, which
    // the acquire of the same image guarantees.
    std::vector<VkSemaphore> renderFinished;

    Attachment depthAttachment;

    // What a multisampled frame is drawn to, each pass resolves it to the swapchain's image.
    Attachment colorAttachment;

    uint32_t imageIndex = 0;
    bool imageAcquired = false;
    bool frameSubmitted = false;
};

} // namespace verktex
