"""Desktop launcher. The game and long-running setup tasks have separate processes."""
from datetime import datetime
import os
from pathlib import Path
import shutil
import sys

from PyQt6.QtCore import (QLockFile, QSize, QProcess, QProcessEnvironment, QSettings, QStandardPaths, Qt)
from PyQt6.QtGui import QIcon
from PyQt6.QtWidgets import (QApplication, QCheckBox, QFileDialog, QFormLayout, QGridLayout,
    QHBoxLayout, QLabel, QMessageBox, QPlainTextEdit, QPushButton, QSlider, QTabWidget,
    QVBoxLayout, QWidget)

import library as lib
import releases
import controller
from english import TEXT
from theme import STYLE, Choice, Cover, icon


def button(title, callback):
    widget = QPushButton(title)
    widget.setCursor(Qt.CursorShape.PointingHandCursor)
    widget.clicked.connect(callback)
    return widget


def label(text, kind="note"):
    widget = QLabel(text)
    widget.setTextFormat(Qt.TextFormat.PlainText)
    widget.setObjectName(kind)
    widget.setWordWrap(kind != "small")
    return widget


def row(*items):
    layout = QHBoxLayout()
    for item in items:
        layout.addWidget(item)
    return layout


DEFAULT_KEYS = dict(zip("start A B X Y Z L R stick_left stick_right stick_up stick_down dpad_up dpad_down dpad_left dpad_right".split(),
                        "Return X Z C S D Q W Left Right Up Down I K J L".split()))


class Launcher(QWidget):
    def __init__(self, home):
        super().__init__()
        self.home = home
        home.mkdir(parents=True, exist_ok=True)
        self.settings = QSettings(str(home / "launcher.ini"), QSettings.Format.IniFormat)
        value = self.settings.value
        self.proc = QProcess(self)
        self.proc.setProcessChannelMode(QProcess.ProcessChannelMode.MergedChannels)
        self.proc.readyReadStandardOutput.connect(self.output)
        self.proc.finished.connect(self.finished)
        self.proc.errorOccurred.connect(self.error)
        self.action = ""
        self.setWindowTitle("Shrek Extra Large · Recompiled")
        self.setStyleSheet(STYLE)
        self.resize(1040, 612)
        frame = QHBoxLayout(self)
        frame.setContentsMargins(0, 0, 0, 0)
        frame.setSpacing(0)
        cover = Cover()
        self.setWindowIcon(QIcon(cover.logo))
        frame.addWidget(cover, 31)
        root = QVBoxLayout()
        frame.addLayout(root, 69)
        root.setContentsMargins(0, 0, 0, 0)
        root.setSpacing(0)
        self.lang = Choice()
        self.lang.setObjectName("language")
        self.lang.setAccessibleName("Язык лаунчера / Launcher language")
        globe = icon(5)
        self.lang.addItem(globe, "Русский")
        self.lang.addItem(globe, "English")
        self.lang.setMinimumWidth(158)
        self.lang.setCurrentIndex(0 if value("language", "en") == "ru" else 1)
        side = QVBoxLayout(cover)
        side.setContentsMargins(16, 0, 16, 25)
        side.addStretch()
        side.addWidget(self.lang, 0, Qt.AlignmentFlag.AlignHCenter)
        self.tabs = QTabWidget()
        self.tabs.setDocumentMode(True)
        self.tabs.setElideMode(Qt.TextElideMode.ElideNone)
        self.tabs.setIconSize(QSize(19, 19))
        self.tabs.tabBar().setCursor(Qt.CursorShape.PointingHandCursor)
        self.tabs.tabBar().setExpanding(True)
        root.addWidget(self.tabs, 1)
        self.pages = []
        self.titles = ("Игра", "Графика", "Управление", "Сохранения", "Журнал")
        for index, title in enumerate(self.titles):
            panel = QWidget()
            layout = QVBoxLayout(panel)
            layout.setContentsMargins(30, 25, 30, 16)
            layout.setSpacing(14)
            self.pages.append(layout)
            self.tabs.addTab(panel, icon(index), title)
        game, graphics, control, saves, log = self.pages

        disc_header = row(label("Диск с игрой", "section"))
        disc_header.addStretch()
        disc_header.addWidget(label("GAMECUBE   /   USA", "small"))
        game.addLayout(disc_header)
        self.image = Path(value("image", str(next((lib.ROOT / "workspace/runtime/extracted").glob("*.iso"), ""))))
        self.disc = label("")
        self.browse_button = button("Выбрать образ…", self.browse)
        disc_options = QGridLayout()
        disc_options.setHorizontalSpacing(24)
        disc_options.setVerticalSpacing(10)
        disc_options.setColumnStretch(0, 1)
        disc_options.addWidget(self.disc, 0, 0)
        disc_options.addWidget(self.browse_button, 0, 1)
        self.version = label("")
        self.build = button("Собрать игру", lambda: self.start("build"))
        self.build.setMinimumWidth(176)
        disc_options.addWidget(self.version, 1, 0)
        disc_options.addWidget(self.build, 1, 1)
        game.addLayout(disc_options)
        game.addSpacing(16)
        game.addWidget(label("Язык и звук", "section"))
        self.game_lang = Choice()
        self.game_lang.addItem("English", "en")
        self.refresh_ru()
        self.game_lang.currentIndexChanged.connect(self.update_game_language)
        self.language_note = label("")
        self.get_ru = button("Скачать RU с GitHub", lambda: self.start("get-ru"))
        self.game_lang.setMinimumWidth(120)
        game.addLayout(row(QLabel("Язык игры"), self.game_lang, button("Импорт перевода…", self.import_ru), self.get_ru))
        game.addWidget(self.language_note)
        game.addSpacing(4)
        self.volume = QSlider(Qt.Orientation.Horizontal)
        self.volume.setRange(0, 100)
        self.volume.setValue(value("volume", 100, int))
        amount = QLabel(f"{self.volume.value()} %")
        amount.setMinimumWidth(56)
        self.volume.valueChanged.connect(lambda n: amount.setText(f"{n} %"))
        self.surround = QCheckBox("Звук 5.1 из стерео")
        self.surround.setChecked(value("surround", False, bool))
        game.addLayout(row(QLabel("Громкость"), self.volume, amount, self.surround))
        self.auto = QCheckBox("Обновлять моды из GitHub при запуске лаунчера")
        self.auto.setChecked(value("autoMods", False, bool))
        game.addSpacing(4)
        game.addWidget(self.auto)
        game.addStretch()

        graphics.setSpacing(14)
        graphics.addWidget(label("Изображение", "section"))
        self.scale = Choice()
        self.scale.addItems(["1×", "2×", "3×", "4×"])
        self.scale.setCurrentIndex(max(0, min(3, value("scale", 2, int) - 1)))
        self.full = QCheckBox("Полный экран")
        self.full.setChecked(value("fullscreen", False, bool))
        display = QGridLayout()
        display.setHorizontalSpacing(14)
        display.setVerticalSpacing(12)
        display.setColumnStretch(1, 1)
        display.setColumnMinimumWidth(2, 6)
        display.setColumnStretch(4, 1)
        display.addWidget(QLabel("Масштаб рендера"), 0, 0)
        display.addWidget(self.scale, 0, 1)
        display.addWidget(self.full, 0, 3, 1, 2)
        graphics.addLayout(display)
        self.options = {}
        def option(key, choices, default=""):
            box = Choice()
            box.setProperty("key", "true")
            box.addItems(choices)
            box.setCurrentText(value(key, default))
            self.options[key] = box
            return box
        self.aspect = option("aspect", ["4:3", "16:9", "16:10", "21:9"],
                             "16:9" if value("widescreen", False, bool) else "4:3")
        self.fast = QCheckBox("Быстрая загрузка")
        self.fast.setChecked(value("fast-load", False, bool))
        display.addWidget(QLabel("Формат"), 1, 0)
        display.addWidget(self.aspect, 1, 1)
        display.addWidget(QLabel("Интерполяция, FPS"), 1, 3)
        display.addWidget(option("refresh", ["—", "60", "75", "90", "100", "120", "144", "165", "180",
                                             "200", "240", "280", "300", "360"]), 1, 4)
        aa = option("aa", ["—", "FXAA", "MSAA 2×", "MSAA 4×", "MSAA 8×"])
        for i, samples in enumerate((2, 4, 8), 2):
            aa.setItemData(i, f"msaa{samples}")
        display.addWidget(QLabel("Сглаживание"), 2, 0)
        display.addWidget(aa, 2, 1)
        display.addWidget(QLabel("Фильтр"), 2, 3)
        display.addWidget(option("filter", ["GX", "Linear", "4x", "8x", "16x"]), 2, 4)
        self.pixel = QCheckBox("Попиксельное освещение")
        self.pixel.setChecked(value("perPixel", False, bool))
        display.addWidget(self.pixel, 3, 0, 1, 2)
        display.addWidget(self.fast, 3, 3, 1, 2)
        graphics.addSpacing(6)
        graphics.addWidget(label("Текстуры", "section"))
        self.hd = QCheckBox("Текстуры HD 4×")
        self.remove = button("Удалить", self.remove_hd)
        graphics.addLayout(row(self.hd, button("Импорт ZIP…", self.import_hd),
                               button("Скачать HD с GitHub", lambda: self.start("get-hd")), self.remove))
        self.hd_info = label("")
        graphics.addWidget(self.hd_info)
        graphics.addWidget(label("Пакет применяется при запуске. Для возврата к оригиналу снимите галочку."))
        graphics.addStretch()
        if (home / "hd.old").is_dir():
            if (home / "hd").is_dir():
                shutil.rmtree(home / "hd.old")
            else:
                (home / "hd.old").rename(home / "hd")
        self.refresh_hd(value("hd", False, bool))

        control.addWidget(label("Клавиатура", "section"))
        self.keys = {}
        boxes = QHBoxLayout()
        for i, (name, default) in enumerate(DEFAULT_KEYS.items()):
            if i % 6 == 0:
                form = QFormLayout()
                boxes.addLayout(form)
            combo = Choice()
            combo.setProperty("key", "true")
            combo.addItems(list("ABCDEFGHIJKLMNOPQRSTUVWXYZ0123456789") +
                           ["Return", "Left", "Right", "Up", "Down", "Space", "Tab", "Backspace"])
            combo.setCurrentText(value("key/" + name, default))
            name_label = name.replace("stick_", "Stick ").replace("dpad_", "D-pad ").replace("start","Start")
            for word, arrow in zip(("left", "right", "up", "down"), "←→↑↓"):
                name_label = name_label.replace(word, arrow)
            form.addRow(name_label, combo)
            self.keys[name] = combo
        control.addLayout(boxes)
        control.addWidget(label("Первый геймпад SDL подключается автоматически. Камера — правый стик."))
        control.addLayout(row(button("Вернуть стандартные клавиши", self.reset_keys),
                              button("Настроить геймпад…", lambda: controller.edit(self))))

        self.slot = Choice()
        self.slot.addItems(["1", "2", "3"])
        self.slot.setCurrentIndex(max(0, min(2, value("slot", 0, int))))
        self.slot.currentIndexChanged.connect(self.refresh_card)
        saves.addWidget(label("Карта памяти GameCube  ·  512 КиБ", "section"))
        self.card_preview = label("", "section")
        saves.addWidget(self.card_preview)
        self.card_info = label("")
        saves.addWidget(self.card_info)
        self.export = button("Экспорт RAW…", self.export_card)
        saves.addLayout(row(button("Импорт RAW…", self.import_card), self.export))
        saves.addSpacing(5)
        saves.addWidget(label("Резервные копии", "section"))
        self.history = Choice()
        self.recover = button("Восстановить", self.recover_card)
        saves.addLayout(row(self.history, self.recover))
        saves.addWidget(label("Выберите карту внизу окна. При первом запуске пустая карта создастся автоматически."))
        saves.addStretch()
        self.refresh_card()
        self.log = QPlainTextEdit()
        self.log.setReadOnly(True)
        self.log.setMaximumBlockCount(1200)
        log.addWidget(self.log)
        log.addWidget(button("Скопировать журнал", self.copy_log))
        self.status = label("", "status")
        self.play = button("▶   Играть", lambda: self.start("game"))
        self.play.setObjectName("play")
        bar = row(self.status, self.slot, self.play)
        bar.setSpacing(13)
        bar.setStretch(0, 2)
        self.slot.setMinimumWidth(128)
        self.play.setMinimumWidth(176)
        bar.setContentsMargins(30, 17, 30, 18)
        footer = QWidget()
        footer.setObjectName("footer")
        footer.setLayout(bar)
        root.addWidget(footer)
        self.translatable = [(widget, widget.text()) for kind in (QLabel, QPushButton, QCheckBox)
                             for widget in self.findChildren(kind) if widget.text() in TEXT]
        self.lang.currentIndexChanged.connect(self.translate)
        self.translate()
        if self.auto.isChecked() and any(releases.pending(self.home)):
            self.start("update")

    def t(self, text):
        return TEXT.get(text, text) if self.lang.currentIndex() else text

    def translate(self):
        self.settings.setValue("language", "en" if self.lang.currentIndex() else "ru")
        for widget, source in self.translatable:
            widget.setText(self.t(source))
        for i, title in enumerate(self.titles):
            self.tabs.setTabText(i, self.t(title))
        for i in range(3):
            self.slot.setItemText(i, f"{self.t('Карта')} {i+1}")
        for widget, title in ((self.slot, "Карта памяти"), (self.volume, "Громкость"),
                              (self.game_lang, "Язык игры"), (self.scale, "Масштаб рендера"),
                              (self.aspect, "Формат"), (self.options["refresh"], "Интерполяция, FPS"),
                              (self.options["aa"], "Сглаживание"), (self.options["filter"], "Фильтр")):
            widget.setAccessibleName(self.t(title))
        self.refresh_game()
        self.update_game_language()
        self.refresh_card()
        self.refresh_hd(self.hd.isChecked())

    def update_game_language(self):
        self.language_note.setText(self.t("Перевод частичный. Оригинальная озвучка сохранена." if
                                          self.game_lang.currentData() == "ru" else "Оригинальные текст и озвучка."))

    def refresh_ru(self):
        self.ru = lib.russian_mod(self.home)
        if self.ru and self.game_lang.findData("ru") < 0:
            self.game_lang.addItem("Русский", "ru")
            self.game_lang.setCurrentIndex(int(self.settings.value("ru", False, bool)))

    @property
    def card(self):
        return self.home / f"slot{self.slot.currentIndex()+1}" / "saves/memcard_a.raw"

    @property
    def binary(self):
        built = self.home / lib.EXE
        return built if built.is_file() else lib.DEV_BUILD / lib.EXE

    def refresh_game(self):
        ok = False
        try:
            if not self.image.is_file():
                raise ValueError("Выберите свой образ ISO, CISO, RVZ или WIA.")
            lib.verify_image(self.image)
            self.disc.setText(f"{self.image.name}\nGS9E6S   ·   USA   ·   {self.t('DOL проверен')}")
            self.disc.setToolTip(str(self.image))
            ok = True
        except (ValueError, OSError, ImportError) as err:
            self.disc.setText(self.t(str(err)))
        installed = self.binary.is_file()
        self.version.setText(self.t("Локальная сборка готова" if installed else "Для первой сборки нужны CMake, Ninja, компилятор и SDL2."))
        self.build.setText(self.t("Пересобрать" if installed else "Собрать игру"))
        self.build.setEnabled(ok)
        self.get_ru.setEnabled(ok)
        self.play.setEnabled(ok and installed)
        self.status.setText(self.t("Готово к запуску" if self.play.isEnabled() else
                                   "Соберите игру" if ok else "Выберите диск для начала"))
        for widget, primary in ((self.browse_button, not ok), (self.build, ok and not installed)):
            name = "browse" if primary else ""
            if widget.objectName() != name:
                widget.setObjectName(name)
                widget.style().polish(widget)
        return ok

    def browse(self):
        path, _ = QFileDialog.getOpenFileName(self, self.t("Выберите диск USA"), "",
                                              "GameCube (*.iso *.ciso *.rvz *.wia *.ISO *.CISO *.RVZ *.WIA)")
        if path:
            if Path(path).suffix.lower() in (".rvz", ".wia"):
                self.start("disc", str(Path(path).resolve()))
                return
            self.image = Path(path).resolve()
            if self.refresh_game():
                self.settings.setValue("image", str(self.image))
                if not self.binary.is_file():
                    self.start("build")

    def reset_keys(self):
        for name, combo in self.keys.items():
            combo.setCurrentText(DEFAULT_KEYS[name])

    def refresh_card(self):
        path = self.card
        preview = lib.card_preview(path)
        self.card_preview.setText(preview)
        self.card_preview.setVisible(bool(preview))
        state = self.t("На диске" if path.is_file() else "Новая карта")
        self.card_info.setText(f"{self.slot.currentText()}   ·   {state}   ·   {path.name}")
        self.card_info.setToolTip(str(path))
        self.export.setEnabled(path.is_file())
        self.history.clear()
        for copy in sorted(path.parent.parent.glob("backups/*.raw"), key=lambda f: f.stat().st_mtime, reverse=True):
            self.history.addItem(datetime.fromtimestamp(copy.stat().st_mtime).strftime("%d.%m.%Y   %H:%M:%S") + "   " + copy.stem[:8], str(copy))
        if self.history.count():
            self.history.setCurrentIndex(0)
        self.history.setPlaceholderText(self.t("Копий пока нет"))
        self.history.setEnabled(self.history.count() > 0)
        self.recover.setEnabled(self.history.count() > 0)

    def transfer(self, source, target):
        if target.exists() and QMessageBox.question(self, self.t("Замена карты"), self.t("Заменить выбранную карту? Текущая версия останется в резервных копиях.")) != QMessageBox.StandardButton.Yes:
            return
        try:
            lib.restore(source, target)
            self.refresh_card()
            self.status.setText(self.t("Карта восстановлена"))
        except (OSError, ValueError) as err:
            QMessageBox.warning(self, self.t("Карта памяти"), self.t(str(err)))

    def import_card(self):
        path, _ = QFileDialog.getOpenFileName(self, self.t("Импорт карты"), "", "GameCube (*.raw)")
        if path:
            self.transfer(Path(path), self.card)

    def recover_card(self):
        self.transfer(Path(self.history.currentData()), self.card)

    def export_card(self):
        path, _ = QFileDialog.getSaveFileName(self, self.t("Экспорт карты"), "memcard_a.raw", "GameCube (*.raw)")
        if path:
            try:
                dst = Path(path)
                if dst.resolve().is_relative_to(self.home.resolve()):
                    raise ValueError("Для экспорта выберите папку вне библиотеки игры.")
                lib.write_file(dst, lib.read_card(self.card))
                self.status.setText(self.t("Карта экспортирована"))
            except (OSError, ValueError) as err:
                QMessageBox.warning(self, self.t("Карта памяти"), self.t(str(err)))

    def import_ru(self):
        path, _ = QFileDialog.getOpenFileName(self, self.t("Русский перевод"), "", "ZIP (*.zip)")
        if path:
            self.start("ru", path)

    def import_hd(self):
        path, _ = QFileDialog.getOpenFileName(self, self.t("Текстуры 4×"), "", "ZIP (*.zip)")
        if path:
            self.start("hd", path)

    def remove_hd(self):
        if QMessageBox.question(self, self.t("Текстуры HD"), self.t("Удалить установленный пакет?")) == QMessageBox.StandardButton.Yes:
            try:
                shutil.rmtree(self.home / "hd")
                self.refresh_hd(False)
            except OSError as err:
                QMessageBox.warning(self, "HD", self.t(str(err)))

    def refresh_hd(self, enabled):
        digest = self.home / "hd/SHA256"
        self.hd.setEnabled(digest.is_file())
        self.remove.setEnabled(digest.is_file())
        self.hd.setChecked(digest.is_file() and enabled)
        self.hd_info.setText("SHA-256   " + digest.read_text().strip() if digest.is_file()
                             else self.t("Пакет не установлен. Выберите ZIP с PNG для этого порта."))

    def save(self):
        if self.ru:
            self.settings.setValue("ru", self.game_lang.currentData() == "ru")
        for name, value in (("slot", self.slot.currentIndex()),
                            ("scale", self.scale.currentIndex()+1), ("fullscreen", self.full.isChecked()),
                            ("surround", self.surround.isChecked()), ("perPixel", self.pixel.isChecked()),
                            ("fast-load", self.fast.isChecked()), ("autoMods", self.auto.isChecked()),
                            ("volume", self.volume.value()), ("hd", self.hd.isChecked())):
            self.settings.setValue(name, value)
        for name, combo in self.keys.items():
            self.settings.setValue("key/" + name, combo.currentText())
        for key, box in self.options.items():
            self.settings.setValue(key, box.currentText())
        self.settings.sync()

    def start(self, action, archive=""):
        if self.action or (action in ("game", "build") and not self.refresh_game()):
            return
        self.save()
        env = QProcessEnvironment.systemEnvironment()
        for key in env.keys():
            if key.startswith("GCN_"):
                env.remove(key)
        env.insert("SHREK_UI", "en" if self.lang.currentIndex() else "ru")
        cwd = self.home
        if action == "game":
            keys = {k: c.currentText() for k, c in self.keys.items()}
            if len(set(keys.values())) != len(keys):
                self.tabs.setCurrentIndex(2)
                self.status.setText(self.t("Одна клавиша назначена дважды."))
                return
            cwd = self.card.parent.parent
            try:
                cwd.mkdir(parents=True, exist_ok=True)
                lib.backup(self.card)
                if keys != DEFAULT_KEYS:
                    controls = "".join(f"{k} = key {v}\n" for k, v in keys.items())
                    lib.write_file(cwd / "launcher-keys.txt", controls.encode())
            except (OSError, ValueError) as err:
                QMessageBox.warning(self, self.t("Подготовка карты"), self.t(str(err)))
                return
            env.insert("GCN_VOLUME", str(self.volume.value()))
            if self.surround.isChecked():
                env.insert("GCN_AUDIO_CHANNELS", "6")
            if self.game_lang.currentData() == "ru":
                env.insert("GCN_MOD", str(self.ru))
            if self.hd.isChecked():
                env.insert("GCN_HD_DIR", str(self.home / "hd"))
            program = self.binary
            args = [str(self.image), "--no-input-log", f"--scale={self.scale.currentIndex()+1}"]
            if keys != DEFAULT_KEYS:
                args.extend(["--custom-keyboard", "--controls=launcher-keys.txt"])
            if self.full.isChecked():
                args.append("--fullscreen")
            controller.configure(env, self.settings)
            for key, box in self.options.items():
                if box.currentIndex():
                    value = box.currentData() or box.currentText().lower()
                    args.append("--widescreen" if value == "16:9" else f"--{key}={value}")
            if self.pixel.isChecked():
                args.append("--lighting=pixel")
            if self.fast.isChecked():
                args.append("--fast-load")
        else:
            program = Path(sys.executable)
            args = [str(Path(lib.__file__)), action, str(self.home), archive or str(self.image)]
            if action == "ru":
                args.append(str(self.image))
        self.action = action
        self.log.clear()
        self.proc.setProcessEnvironment(env)
        self.proc.setWorkingDirectory(str(cwd))
        self.proc.start(str(program), args)
        self.play.setEnabled(False)
        self.lang.setEnabled(False)
        self.slot.setEnabled(False)
        for page in self.pages[:-1]:
            page.parentWidget().setEnabled(False)
        status = "update" if action.startswith("get-") else action
        self.status.setText(self.t({"update":"Загрузка модов с GitHub…", "game":"Игра запущена", "build":"Сборка…", "hd":"Установка HD…",
                                    "ru":"Установка перевода…",
                                    "disc":"Распаковка и проверка диска…"}[status]))
        if action != "game":
            self.tabs.setCurrentIndex(4)

    def output(self):
        self.log.appendPlainText(bytes(self.proc.readAllStandardOutput()).decode("utf-8","replace").rstrip())

    def error(self, code):
        if code == QProcess.ProcessError.FailedToStart:
            self.log.appendPlainText(self.proc.errorString())
            self.finished(1)

    def finished(self, code):
        self.output()
        for page in self.pages[:-1]:
            page.parentWidget().setEnabled(True)
        self.lang.setEnabled(True)
        self.slot.setEnabled(True)
        if self.action == "disc" and code == 0:
            self.image = self.home / lib.IMPORTED_ISO
            self.settings.setValue("image", str(self.image))
        self.refresh_game()
        self.refresh_card()
        if self.action == "game" and code == 42:
            self.tabs.setCurrentIndex(3)
            self.status.setText(self.t("Карта заполнена. Выберите другой слот."))
        elif code:
            self.tabs.setCurrentIndex(4)
            self.status.setText(f"{self.t('Ошибка запуска или выполнения')} ({code})")
        elif self.action in ("ru", "get-ru"):
            self.refresh_ru()
            self.tabs.setCurrentIndex(0)
            self.status.setText(self.t("Русский перевод установлен."))
        elif self.action in ("hd", "get-hd"):
            self.refresh_hd(True)
            self.tabs.setCurrentIndex(1)
        elif self.action == "update":
            self.refresh_ru()
            self.refresh_hd(self.settings.value("hd", False, bool))
            self.tabs.setCurrentIndex(0)
        elif self.action in ("build", "disc"):
            self.tabs.setCurrentIndex(0)
        build = self.action == "disc" and not code and not self.binary.is_file()
        self.action = ""
        if build:
            self.start("build")

    def copy_log(self):
        text = self.log.toPlainText()
        for path in (self.image, self.home, lib.ROOT, Path.home()):
            if path.is_absolute():
                text = text.replace(str(path), "<local>")
        QApplication.clipboard().setText(text)

    def closeEvent(self, event):
        if self.action:
            self.status.setText(self.t("Дождитесь завершения процесса."))
            event.ignore()
        else:
            self.save()
            event.accept()


def main():
    app = QApplication(sys.argv)
    app.setApplicationName("ShrekExtraLarge")
    home = Path(os.getenv("SHREK_HOME") or QStandardPaths.writableLocation(QStandardPaths.StandardLocation.AppLocalDataLocation)).resolve()
    home.mkdir(parents=True, exist_ok=True)
    lock = QLockFile(str(home / "launcher.lock"))
    lock.setStaleLockTime(0)
    if not lock.tryLock(0):
        QMessageBox.warning(None, "Shrek Extra Large", "The library is already open or not writable.\nБиблиотека уже открыта или недоступна для записи.")
        return 1
    window = Launcher(home)
    window.show()
    return app.exec()


if __name__ == "__main__":
    sys.exit(main())
