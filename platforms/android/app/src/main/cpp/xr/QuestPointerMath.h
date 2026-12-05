#pragma once

#include <cmath>

// Ray/screen intersection in the same local coordinates used by the OpenXR composition layers.
// Kept independent of OpenXR so curved and flat screen hit testing can be checked on the host.
namespace ArmsX2Xr::PointerMath
{
	struct Vec3 { float x, y, z; };
	struct Quat { float x, y, z, w; };
	struct Pose { Quat orientation; Vec3 position; };
	struct Point { float u, v; };
	struct Trigger
	{
		bool armed = false;
		bool down = false;

		bool Update(float value, bool valid, bool menu_chord)
		{
			if (value <= 0.4f)
				armed = true;
			else if (menu_chord || !valid)
				armed = false;
			down = valid && !menu_chord && armed && (down ? value > 0.4f : value > 0.6f);
			return down;
		}
	};

	inline Vec3 Rotate(Quat q, Vec3 v)
	{
		const Vec3 t{2.0f * (q.y * v.z - q.z * v.y), 2.0f * (q.z * v.x - q.x * v.z),
			2.0f * (q.x * v.y - q.y * v.x)};
		return {v.x + q.w * t.x + q.y * t.z - q.z * t.y,
			v.y + q.w * t.y + q.z * t.x - q.x * t.z,
			v.z + q.w * t.z + q.x * t.y - q.y * t.x};
	}

	inline bool Hit(const Pose& screen, const Pose& aim, bool curved, float width, float distance,
		float aspect, Point& result)
	{
		if (!(width > 0.0f && distance > 0.0f && aspect > 0.0f))
			return false;
		const Quat inverse{-screen.orientation.x, -screen.orientation.y, -screen.orientation.z, screen.orientation.w};
		const Vec3 offset{aim.position.x - screen.position.x, aim.position.y - screen.position.y,
			aim.position.z - screen.position.z};
		const Vec3 origin = Rotate(inverse, offset);
		const Vec3 direction = Rotate(inverse, Rotate(aim.orientation, {0.0f, 0.0f, -1.0f}));
		float x, y;
		if (curved)
		{
			const float a = direction.x * direction.x + direction.z * direction.z;
			const float b = 2.0f * (origin.x * direction.x + origin.z * direction.z);
			const float c = origin.x * origin.x + origin.z * origin.z - distance * distance;
			const float disc = b * b - 4.0f * a * c;
			if (a < 1e-8f || disc < 0.0f)
				return false;
			const float root = std::sqrt(disc);
			float t = (-b - root) / (2.0f * a);
			// Only the inside of a cylinder is visible. The outward crossing is its visible side.
			if (t <= 0.0f || ((origin.x + t * direction.x) * direction.x + (origin.z + t * direction.z) * direction.z) <= 0.0f)
				t = (-b + root) / (2.0f * a);
			if (t <= 0.0f)
				return false;
			const float hx = origin.x + t * direction.x;
			const float hz = origin.z + t * direction.z;
			const float angle = 2.0f * std::atan((width * 0.5f) / distance);
			x = std::atan2(hx, -hz) / angle + 0.5f;
			y = 0.5f - (origin.y + t * direction.y) / (distance * angle / aspect);
		}
		else
		{
			if (direction.z >= -1e-6f)
				return false;
			const float t = -origin.z / direction.z;
			if (t <= 0.0f)
				return false;
			x = 0.5f + (origin.x + t * direction.x) / width;
			y = 0.5f - (origin.y + t * direction.y) / (width / aspect);
		}
		if (!std::isfinite(x) || !std::isfinite(y) || x < 0.0f || x > 1.0f || y < 0.0f || y > 1.0f)
			return false;
		result = {x, y};
		return true;
	}
}
