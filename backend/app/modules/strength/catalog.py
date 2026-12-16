"""Built-in exercise suggestions.

These are typing hints only: nothing is stored until the owner logs a set with one of them,
which creates the entry in their own library (see service.resolve_exercise).
"""

from typing import NamedTuple


class CatalogExercise(NamedTuple):
    name: str
    muscle_group: str
    equipment: str
    measure: str


CATALOG: tuple[CatalogExercise, ...] = (
    CatalogExercise("杠铃卧推", "chest", "barbell", "weight_reps"),
    CatalogExercise("哑铃卧推", "chest", "dumbbell", "weight_reps"),
    CatalogExercise("上斜哑铃卧推", "chest", "dumbbell", "weight_reps"),
    CatalogExercise("坐姿推胸", "chest", "machine", "weight_reps"),
    CatalogExercise("蝴蝶机夹胸", "chest", "machine", "weight_reps"),
    CatalogExercise("龙门架夹胸", "chest", "cable", "weight_reps"),
    CatalogExercise("俯卧撑", "chest", "bodyweight", "reps"),
    CatalogExercise("双杠臂屈伸", "chest", "bodyweight", "reps"),
    CatalogExercise("引体向上", "back", "bodyweight", "reps"),
    CatalogExercise("高位下拉", "back", "cable", "weight_reps"),
    CatalogExercise("坐姿划船", "back", "cable", "weight_reps"),
    CatalogExercise("杠铃划船", "back", "barbell", "weight_reps"),
    CatalogExercise("单臂哑铃划船", "back", "dumbbell", "weight_reps"),
    CatalogExercise("硬拉", "back", "barbell", "weight_reps"),
    CatalogExercise("山羊挺身", "back", "bodyweight", "reps"),
    CatalogExercise("杠铃推举", "shoulders", "barbell", "weight_reps"),
    CatalogExercise("哑铃推举", "shoulders", "dumbbell", "weight_reps"),
    CatalogExercise("哑铃侧平举", "shoulders", "dumbbell", "weight_reps"),
    CatalogExercise("反向飞鸟", "shoulders", "machine", "weight_reps"),
    CatalogExercise("面拉", "shoulders", "cable", "weight_reps"),
    CatalogExercise("哑铃弯举", "arms", "dumbbell", "weight_reps"),
    CatalogExercise("杠铃弯举", "arms", "barbell", "weight_reps"),
    CatalogExercise("锤式弯举", "arms", "dumbbell", "weight_reps"),
    CatalogExercise("绳索下压", "arms", "cable", "weight_reps"),
    CatalogExercise("哑铃颈后臂屈伸", "arms", "dumbbell", "weight_reps"),
    CatalogExercise("杠铃深蹲", "legs", "barbell", "weight_reps"),
    CatalogExercise("高脚杯深蹲", "legs", "dumbbell", "weight_reps"),
    CatalogExercise("腿举", "legs", "machine", "weight_reps"),
    CatalogExercise("坐姿腿屈伸", "legs", "machine", "weight_reps"),
    CatalogExercise("俯卧腿弯举", "legs", "machine", "weight_reps"),
    CatalogExercise("保加利亚分腿蹲", "legs", "dumbbell", "weight_reps"),
    CatalogExercise("箭步蹲", "legs", "dumbbell", "weight_reps"),
    CatalogExercise("提踵", "legs", "machine", "weight_reps"),
    CatalogExercise("罗马尼亚硬拉", "glutes", "barbell", "weight_reps"),
    CatalogExercise("臀推", "glutes", "barbell", "weight_reps"),
    CatalogExercise("髋外展", "glutes", "machine", "weight_reps"),
    CatalogExercise("平板支撑", "core", "bodyweight", "duration"),
    CatalogExercise("侧平板支撑", "core", "bodyweight", "duration"),
    CatalogExercise("卷腹", "core", "bodyweight", "reps"),
    CatalogExercise("悬垂举腿", "core", "bodyweight", "reps"),
    CatalogExercise("死虫", "core", "bodyweight", "reps"),
    CatalogExercise("壶铃摇摆", "full_body", "kettlebell", "weight_reps"),
    CatalogExercise("波比跳", "full_body", "bodyweight", "reps"),
    CatalogExercise("跳绳", "cardio", "other", "duration"),
)

BY_NAME: dict[str, CatalogExercise] = {item.name.lower(): item for item in CATALOG}
