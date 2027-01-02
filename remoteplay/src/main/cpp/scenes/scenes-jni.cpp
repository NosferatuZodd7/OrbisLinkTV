// SPDX-License-Identifier: AGPL-3.0-or-later
//
// The JNI of AsciiScene.kt over orbislink/ascii/, which is OrbisLink's own engine, file for file: change it there, not here.
#include <jni.h>

#include <memory>
#include <utility>
#include <vector>

#include "orbislink/ascii/ascii_scene.h"

using namespace orbislink::ascii;

namespace {

struct Drawing {
	std::unique_ptr<Scene> scene;
	std::vector<Cell> cells;
	std::vector<std::uint8_t> coverage;
	Atlas atlas;
	int columns, rows;
};

std::string text(JNIEnv *env, jstring from)
{
	const char *chars = env->GetStringUTFChars(from, nullptr);
	if(!chars)
		return {};
	std::string name(chars);
	env->ReleaseStringUTFChars(from, chars);
	return name;
}

} // namespace

#define SCENE(name) Java_io_github_nosferatuzodd7_orbislinktv_remoteplay_scene_SceneNative_##name

// `letters`: 95 pictures of cellWidth x cellHeight, one byte a pixel (Atlas). 0 for a scene that does not exist.
extern "C" JNIEXPORT jlong JNICALL SCENE(create)(JNIEnv *env, jobject, jstring name, jint columns, jint rows, jbyteArray letters, jint cellWidth, jint cellHeight)
{
	if(columns < 1 || rows < 1 || cellWidth < 1 || cellHeight < 1 || env->GetArrayLength(letters) != 95 * cellWidth * cellHeight)
		return 0;
	auto drawing = std::make_unique<Drawing>();
	drawing->scene = makeScene(text(env, name));
	if(!drawing->scene)
		return 0;
	drawing->columns = columns;
	drawing->rows = rows;
	drawing->cells.resize(std::size_t(columns) * rows);
	drawing->coverage.resize(env->GetArrayLength(letters));
	env->GetByteArrayRegion(letters, 0, env->GetArrayLength(letters), reinterpret_cast<jbyte *>(drawing->coverage.data()));
	drawing->atlas = { cellWidth, cellHeight, drawing->coverage.data() };
	drawing->scene->resize(columns, rows, float(cellWidth) / cellHeight);
	return reinterpret_cast<jlong>(drawing.release());
}

// The scene at `seconds` into `pixels`, a direct buffer of columns * cellWidth by rows * cellHeight, for an ARGB_8888 bitmap. Allocates nothing.
extern "C" JNIEXPORT jboolean JNICALL SCENE(draw)(JNIEnv *env, jobject, jlong handle, jdouble seconds, jobject pixels)
{
	auto *drawing = reinterpret_cast<Drawing *>(handle);
	void *out = env->GetDirectBufferAddress(pixels);
	const int width = drawing->columns * drawing->atlas.cellWidth, height = drawing->rows * drawing->atlas.cellHeight;
	if(!out || env->GetDirectBufferCapacity(pixels) < jlong(width) * height * 4)
		return JNI_FALSE;
	drawing->scene->draw(seconds, Look{}, drawing->cells.data());
#ifdef __ANDROID__ // the pictures of ScreenshotTest are made on a PC, where Skia's bytes are in the engine's own order
	// The engine writes 0xAARRGGBB and the bitmap's bytes are R, G, B, A: red and blue change places here, where they are few.
	for(Cell &cell : drawing->cells) {
		std::swap(cell.red, cell.blue);
		std::swap(cell.glowRed, cell.glowBlue);
	}
#endif
	paint(drawing->cells.data(), drawing->columns, drawing->rows, drawing->atlas, static_cast<std::uint32_t *>(out), width);
	return JNI_TRUE;
}

extern "C" JNIEXPORT jdouble JNICALL SCENE(stillSecond)(JNIEnv *env, jobject, jstring name)
{
	return stillSecond(text(env, name));
}

extern "C" JNIEXPORT void JNICALL SCENE(destroy)(JNIEnv *, jobject, jlong handle)
{
	delete reinterpret_cast<Drawing *>(handle);
}
