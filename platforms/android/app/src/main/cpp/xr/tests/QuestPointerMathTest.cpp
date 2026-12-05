#include "xr/QuestPointerMath.h"

#include <cmath>
#include <cstdio>

using namespace ArmsX2Xr::PointerMath;

static int failures = 0;
#define CHECK(x) do { if (!(x)) { std::fprintf(stderr, "FAIL line %d: %s\n", __LINE__, #x); failures++; } } while (0)
static bool near(float a, float b) { return std::fabs(a - b) < 0.0001f; }
static Quat yaw(float angle) { return {0.0f, std::sin(angle / 2.0f), 0.0f, std::cos(angle / 2.0f)}; }

int main()
{
	const Quat identity{0, 0, 0, 1};
	const Pose flat{identity, {0, 0, -2}};
	const Pose curved{identity, {0, 0, 0}};
	Pose aim{identity, {0, 0, 0}};
	Point p{};
	CHECK(Hit(flat, aim, false, 4, 2, 2, p) && near(p.u, 0.5f) && near(p.v, 0.5f));
	aim.position = {1, 0.5f, 0};
	CHECK(Hit(flat, aim, false, 4, 2, 2, p) && near(p.u, 0.75f) && near(p.v, 0.25f));
	aim.position = {3, 0, 0};
	CHECK(!Hit(flat, aim, false, 4, 2, 2, p));
	aim = {yaw(3.1415926536f), {0, 0, 0}};
	CHECK(!Hit(flat, aim, false, 4, 2, 2, p));
	aim = {identity, {0, 0, 0}};
	CHECK(Hit(curved, aim, true, 4, 2, 2, p) && near(p.u, 0.5f) && near(p.v, 0.5f));
	aim.orientation = yaw(-3.1415926536f / 8.0f);
	CHECK(Hit(curved, aim, true, 4, 2, 2, p) && near(p.u, 0.75f) && near(p.v, 0.5f));
	aim.orientation = yaw(-3.1415926536f / 2.0f);
	CHECK(!Hit(curved, aim, true, 4, 2, 2, p));
	// Rotate and translate screen and controller together: their hit stays centred.
	const Pose turned{yaw(0.7f), {2, 1, 3}};
	aim = {turned.orientation, turned.position};
	CHECK(Hit(turned, aim, true, 4, 2, 2, p) && near(p.u, 0.5f) && near(p.v, 0.5f));
	CHECK(!Hit(turned, aim, true, 0, 2, 2, p));
	Trigger trigger;
	CHECK(!trigger.Update(1.0f, true, false)); // held when the menu opened
	CHECK(!trigger.Update(0.0f, true, false));
	CHECK(trigger.Update(0.7f, true, false));
	CHECK(trigger.Update(0.5f, true, false)); // hysteresis keeps a drag held
	CHECK(!trigger.Update(0.5f, false, false)); // tracking loss cancels
	CHECK(!trigger.Update(0.8f, true, false)); // re-entry while held cannot click
	CHECK(!trigger.Update(0.0f, true, false));
	CHECK(!trigger.Update(0.8f, true, true)); // Menu + trigger is a recenter chord
	CHECK(!trigger.Update(0.8f, true, false));
	CHECK(!trigger.Update(0.0f, true, false));
	CHECK(trigger.Update(0.8f, true, false));
	std::puts(failures ? "FAILED" : "ALL PASS");
	return failures ? 1 : 0;
}
