"""Standard SDL button bindings and independent stick dead zones."""
from PyQt6.QtWidgets import (QDialog, QDialogButtonBox, QFormLayout, QHBoxLayout,
                             QSpinBox, QVBoxLayout)

from theme import Choice

DEFAULT = "a,x,b,y,start,rightshoulder,dpup,dpdown,dpleft,dpright,lefttrigger,righttrigger".split(",")
INPUTS = dict(zip(DEFAULT + ["back", "leftshoulder", "leftstick", "rightstick"],
                  "A X B Y Start RB ↑ ↓ ← → LT RT Back LB LS RS".split()))
TARGETS = "A B X Y Start Z ↑ ↓ ← → L R".split()
ZONES = (("deadzone", 4000), ("c_deadzone", 1000))
BOOK_PROMPTS = {"auto": "Авто", "keyboard": "Клавиатура", "xbox": "Xbox",
                "playstation": "PlayStation", "switch": "Nintendo Switch", "original": "GameCube (оригинал)"}


def read(settings):
    buttons = settings.value("pad/buttons", "").split(",")
    if len(buttons) != len(DEFAULT) or not all(b in INPUTS for b in buttons):
        buttons = DEFAULT
    zones = []
    for key, default in ZONES:
        value = settings.value("pad/"+key, default, int)
        zones.append(value if 0 <= value <= 31129 else default)
    return buttons, zones


def configure(env, settings):
    buttons, zones = read(settings)
    prompts = settings.value("bookPrompts", "auto")
    env.insert("GCN_BOOK_PROMPTS", prompts if prompts in BOOK_PROMPTS else "auto")
    env.insert("GCN_PAD_BUTTONS", ",".join(buttons))
    for (key, _), value in zip(ZONES, zones):
        env.insert("GCN_PAD_"+key.upper(), str(value))


def edit(parent):
    t = parent.t
    dialog = QDialog(parent)
    dialog.setWindowTitle(t("Геймпад SDL"))
    layout = QVBoxLayout(dialog)
    columns = QHBoxLayout()
    layout.addLayout(columns)
    buttons, zones = read(parent.settings)
    boxes, fields = [], []
    for i, (name, value) in enumerate(zip(TARGETS, buttons)):
        if not i % 6:
            form = QFormLayout()
            columns.addLayout(form)
        box = Choice()
        box.setProperty("key", "true")
        for code, text in INPUTS.items():
            box.addItem(text, code)
        box.setCurrentIndex(box.findData(value))
        form.addRow(name, box)
        boxes.append(box)
    form = QFormLayout()
    layout.addLayout(form)
    for name, value in zip(("Мёртвая зона левого стика", "Мёртвая зона камеры"), zones):
        field = QSpinBox()
        field.setRange(0, 31129)
        field.setSuffix(" / 32767")
        field.setSingleStep(250)
        field.setValue(value)
        form.addRow(t(name), field)
        fields.append(field)
    def reset():
        for box, button in zip(boxes, DEFAULT):
            box.setCurrentIndex(box.findData(button))
        for field, (_, default) in zip(fields, ZONES):
            field.setValue(default)
    actions = QDialogButtonBox()
    role = QDialogButtonBox.ButtonRole
    actions.addButton(t("Сбросить"), role.ResetRole).clicked.connect(reset)
    actions.addButton(t("Отмена"), role.RejectRole).clicked.connect(dialog.reject)
    actions.addButton(t("Применить"), role.AcceptRole).clicked.connect(dialog.accept)
    layout.addWidget(actions)
    if dialog.exec():
        parent.settings.setValue("pad/buttons", ",".join(box.currentData() for box in boxes))
        for (key, _), field in zip(ZONES, fields):
            parent.settings.setValue("pad/"+key, field.value())
