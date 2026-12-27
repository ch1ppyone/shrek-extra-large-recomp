"""Artwork and light/dark contrast shared across the desktop launcher."""
from pathlib import Path

from PyQt6.QtCore import QPointF, QRectF, Qt
from PyQt6.QtGui import QColor, QIcon, QLinearGradient, QPainter, QPen, QPixmap
from PyQt6.QtSvg import QSvgRenderer
from PyQt6.QtWidgets import QComboBox, QWidget

ART = Path(__file__).with_name("art")

STYLE = """
QWidget { background: #101f1c; color: #f4f1de; font-size: 14px; }
QLabel, QCheckBox, QSlider { background: transparent; }
QWidget#footer { background: #0c1917; border-top: 1px solid #2d4039; }
QTabWidget::pane { border: 0; border-top: 1px solid #31453c; }
QTabBar::tab { background: #0c1917; color: #a7beb1; padding: 21px 13px 18px; border-bottom: 3px solid transparent; font-weight: 600; }
QTabBar::tab:selected { background: #182b23; color: #ffda84; border-bottom: 3px solid #e8ba60; }
QTabBar::tab:hover { color: white; background: #20372d; }
QPushButton, QComboBox, QSpinBox {
  padding: 10px 14px; background: #21382f; border-radius: 8px; border: 1px solid #405a4b;
  selection-background-color: #445e41; selection-color: #fff3be;
}
QPushButton:hover, QComboBox:hover { background: #2f4d3c; border-color: #73956f; }
QPushButton:pressed { background: #14281e; }
QPushButton:focus, QComboBox:focus, QPlainTextEdit:focus, QSpinBox:focus {border: 1px solid #edc76c;}
QPushButton#play, QPushButton#browse {
  background: qlineargradient(x1:0, y1:0, x2:0, y2:1, stop:0 #ffde8a, stop:1 #efb54f);
  color: #1b291a; font-weight: bold; border: 1px solid #ffe2a1;
}
QPushButton#play { font-size: 17px; padding: 14px 28px; }
QPushButton#play:hover, QPushButton#browse:hover { background:#ffe5a0; }
QPushButton#play:pressed, QPushButton#browse:pressed { background:#daa441; }
QPushButton#play:focus, QPushButton#browse:focus { border: 2px solid white; }
QPushButton:disabled, QPushButton#play:disabled, QPushButton#browse:disabled, QComboBox:disabled {
  color: #82998d; background: #192d26; border: 1px solid #2c4238;
}
QLabel#section {color:#ffe7ab; font: bold 22px "Georgia"; }
QLabel#small {color:#d0d8bc; font-size:11px; font-weight:600; letter-spacing:1.6px; }
QLabel#note {color:#b4c9bd; font-size:14px;}
QLabel#status {color:#c1d8b3; font-weight:500; }
QPlainTextEdit { background:#0b1713; border:1px solid #314c41; border-radius:8px; padding:10px; font:13px monospace; }
QCheckBox { spacing:9px; }
QCheckBox:disabled {color: #879d90;}
QCheckBox::indicator {width:17px; height:17px; border-radius:5px; background:#192e27; border:1px solid #73927f;}
QCheckBox::indicator:checked {background:#f9cc69; border:4px solid #40593d; width:11px; height:11px;}
QCheckBox::indicator:disabled {border-color:#44574e;}
QCheckBox::indicator:hover, QCheckBox::indicator:focus {border-color:#e6c574;}
QComboBox {background:#152a24; padding:9px 13px;}
QComboBox[key="true"] {padding:6px 10px;}
QComboBox::drop-down {width:26px; border:none;}
QComboBox::down-arrow {image:none;}
QComboBox#language { background: rgba(13, 30, 25, 218); border:1px solid #81957a; font-size:14px; padding:9px 13px;}
QComboBox#language:focus, QComboBox#language:hover {border-color:#ffe2a1;}
QSlider::groove:horizontal { height:5px; background:#344f42; border-radius:2px; }
QSlider::sub-page:horizontal { background:#ecbd69; }
QSlider::handle:horizontal { width:16px; margin:-6px 0; border-radius:8px; background:#ffdf92; }
QSlider::handle:horizontal:focus {background:white;}
"""

# Simple line icons share the same 24-unit view box, including on high DPI screens.
ICONS = (
    "M8 5h8q4 0 5 5l1 7q0 4-4 2l-3-3H9l-3 3q-4 2-4-2l1-7q1-5 5-5M6 10h4M8 8v4M15 11h.3M18 9h.3",
    "M4 4h16q2 0 2 2v10q0 2-2 2H4q-2 0-2-2V6q0-2 2-2M12 18v3M8 21h8",
    "M3 6h4m5 0h9M3 12h10m5 0h3M3 18h4m5 0h9M12 6a2.5 2.5 0 1 1-5 0 2.5 2.5 0 1 1 5 0M18 12a2.5 2.5 0 1 1-5 0 2.5 2.5 0 1 1 5 0M12 18a2.5 2.5 0 1 1-5 0 2.5 2.5 0 1 1 5 0",
    "M4 3h12l5 5v13H3V3h1M7 3v6h9V3M7 21v-8h10v8",
    "M3 4h18v16H3zM7 9l3 3-3 3M13 15h4",
    "M22 12a10 10 0 1 1-20 0 10 10 0 1 1 20 0M2 12h20M12 2q-9 10 0 20 9-10 0-20",
)


def icon(index):
    pixmap = QPixmap(40, 40)
    pixmap.fill(Qt.GlobalColor.transparent)
    svg = (f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="0 0 24 24"><path d="{ICONS[index]}" '
           'fill="none" stroke="#d4dcb5" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round"/></svg>')
    painter = QPainter(pixmap)
    QSvgRenderer(svg.encode()).render(painter)
    painter.end()
    pixmap.setDevicePixelRatio(2)
    return QIcon(pixmap)


class Choice(QComboBox):
    def paintEvent(self, event):
        super().paintEvent(event)
        p = QPainter(self)
        p.setRenderHint(QPainter.RenderHint.Antialiasing)
        p.setPen(QPen(QColor("#b1c8b6" if self.isEnabled() else "#65776b"), 1.6))
        x, y = self.width() - 17, self.height() / 2
        p.drawPolyline(QPointF(x-4, y-2), QPointF(x, y+2), QPointF(x+4, y-2))


class Cover(QWidget):
    def __init__(self):
        super().__init__()
        self.scene = QPixmap(str(ART / "swamp.png"))
        self.logo = QPixmap(str(ART / "logo.png"))
        self.setMinimumWidth(254)
        self.setAccessibleName("Shrek Extra Large Recomp")

    def paintEvent(self, _):
        p = QPainter(self)
        p.setRenderHint(QPainter.RenderHint.SmoothPixmapTransform)
        w, h = self.width(), self.height()
        if not self.scene.isNull():
            scale = max(w / self.scene.width(), h / self.scene.height())
            source = QRectF(0, 0, w / scale, h / scale)
            source.moveCenter(QRectF(self.scene.rect()).center())
            p.drawPixmap(QRectF(self.rect()), self.scene, source)
        shade = QLinearGradient(0, 0, 0, h)
        shade.setColorAt(0, QColor(4, 17, 15, 126))
        shade.setColorAt(.46, QColor(4, 17, 15, 0))
        shade.setColorAt(.75, QColor(4, 17, 15, 0))
        shade.setColorAt(1, QColor(4, 17, 15, 232))
        p.fillRect(self.rect(), shade)
        if self.logo.isNull():
            p.drawText(0, 30, w, 80, Qt.AlignmentFlag.AlignCenter, self.accessibleName())
            return
        size = self.logo.size().scaled(round(w * .82), round(h * .34), Qt.AspectRatioMode.KeepAspectRatio)
        p.drawPixmap(QRectF((w - size.width()) / 2, h * .033, size.width(), size.height()),
                     self.logo, QRectF(self.logo.rect()))
