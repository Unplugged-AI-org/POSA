#include "onnxruntime_cxx_api.h"
#include <algorithm>
#include <array>
#include <cstdio>
#include <memory>
#include <stdexcept>
#include <string>
#include <vector>

struct Encoder {
    Ort::Env env{ORT_LOGGING_LEVEL_ERROR, "posa"};
    Ort::SessionOptions opts;
    Ort::Session session{nullptr};
    Ort::MemoryInfo cpu{Ort::MemoryInfo::CreateCpu(OrtArenaAllocator, OrtMemTypeDefault)};
    std::vector<std::string> names;

    explicit Encoder(const char *path) {
        opts.SetIntraOpNumThreads(2);
        opts.SetInterOpNumThreads(1);
        session = Ort::Session(env, path, opts);
        Ort::AllocatorWithDefaultOptions allocator;
        for (size_t i = 0; i < session.GetInputCount(); ++i)
            names.emplace_back(session.GetInputNameAllocated(i, allocator).get());
    }
};

extern "C" void *encoder_open(const char *path) {
    try { return new Encoder(path); }
    catch (const std::exception &e) { std::fprintf(stderr, "%s\n", e.what()); return nullptr; }
}

extern "C" void encoder_close(Encoder *encoder) { delete encoder; }

extern "C" int encode(Encoder *encoder, const int64_t *ids, const int64_t *mask, const int64_t *types,
                      size_t count, const char *output, bool mean, float *pooled, size_t dims) {
    try {
        std::array<int64_t, 2> shape{1, static_cast<int64_t>(count)};
        std::vector<Ort::Value> tensors;
        std::vector<const char *> names;
        for (const auto &name : encoder->names) {
            const int64_t *data;
            if (name == "input_ids") data = ids;
            else if (name == "attention_mask") data = mask;
            else if (name == "token_type_ids") data = types;
            else throw std::runtime_error("unknown model input");
            tensors.emplace_back(Ort::Value::CreateTensor<int64_t>(encoder->cpu, const_cast<int64_t *>(data),
                                     count, shape.data(), shape.size()));
            names.push_back(name.c_str());
        }
        auto outputs = encoder->session.Run(Ort::RunOptions{nullptr}, names.data(), tensors.data(),
                                            names.size(), &output, 1);
        auto sizes = outputs[0].GetTensorTypeAndShapeInfo().GetShape();
        if (sizes != std::vector<int64_t>{1, static_cast<int64_t>(count), static_cast<int64_t>(dims)})
            throw std::runtime_error("unexpected encoder output shape");
        const float *hidden = outputs[0].GetTensorData<float>();
        std::copy(hidden, hidden + dims, pooled);
        if (mean) {
            size_t used = 0;
            std::fill(pooled, pooled + dims, 0.0f);
            for (size_t i = 0; i < count; ++i) {
                if (!mask[i]) continue;
                used++;
                for (size_t d = 0; d < dims; ++d) pooled[d] += hidden[i*dims+d];
            }
            for (size_t d = 0; d < dims; ++d) pooled[d] /= used;
        }
        return 0;
    } catch (const std::exception &e) { std::fprintf(stderr, "%s\n", e.what()); return 1; }
}
