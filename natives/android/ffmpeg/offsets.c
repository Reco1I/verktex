// The offsets FFmpeg.kt reads FFmpeg's structs at, for each ABI. Compile it to assembly for each target
// against the headers of the FFmpeg version and read the values of the globals, see README.md.
#include <stddef.h>
#include <libavcodec/avcodec.h>
#include <libavformat/avformat.h>
#include <libavutil/frame.h>

const long FORMAT_STREAMS = offsetof(AVFormatContext, streams);
const long STREAM_CODECPAR = offsetof(AVStream, codecpar);
const long STREAM_TIME_BASE = offsetof(AVStream, time_base);
const long PARAMETERS_WIDTH = offsetof(AVCodecParameters, width);
const long PARAMETERS_HEIGHT = offsetof(AVCodecParameters, height);
const long FRAME_DATA = offsetof(AVFrame, data);
const long FRAME_LINESIZE = offsetof(AVFrame, linesize);
const long FRAME_WIDTH = offsetof(AVFrame, width);
const long FRAME_HEIGHT = offsetof(AVFrame, height);
const long FRAME_FORMAT = offsetof(AVFrame, format);
const long FRAME_PTS = offsetof(AVFrame, pts);
const long FRAME_BEST_EFFORT_TIMESTAMP = offsetof(AVFrame, best_effort_timestamp);
const long PACKET_STREAM_INDEX = offsetof(AVPacket, stream_index);
const long CODEC_CONTEXT_THREAD_COUNT = offsetof(AVCodecContext, thread_count);
