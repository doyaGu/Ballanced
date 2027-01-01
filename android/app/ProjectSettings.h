#pragma once

#include "NemoAndroid.h"

bool CreateBallanceSettings(CKContext *, CKRenderContext *, const char *file, const char *saves, void **);
void DestroyBallanceSettings(void *);
NemoProjectAction PollBallanceCommands(void *, const char **file);
int CountBallanceSettings(void *);
bool ReadBallanceSetting(void *, int index, NemoProjectSetting *);
bool WriteBallanceSetting(void *, int index, const char *value);
