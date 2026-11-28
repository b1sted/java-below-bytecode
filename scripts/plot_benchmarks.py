#!/usr/bin/env python3

from pathlib import Path

import matplotlib
matplotlib.use("Agg")
import matplotlib.pyplot as plt
import numpy as np

BASE_DIR = Path(__file__).resolve().parent.parent
OUTPUT_DIR = BASE_DIR / "plots"

# Высококонтрастная академическая палитра (читается и в цвете, и в ч/б)
COLOR_UNSAFE = "#1f77b4"     # Темно-синий
COLOR_FFM = "#d62728"        # Бордово-красный
COLOR_SCALAR = "#444444"     # Графитовый
COLOR_VECTOR = "#1f77b4"     # Темно-синий
COLOR_OFFHEAP = "#2ca02c"    # Лесной зеленый
COLOR_UNROLLED = "#d62728"   # Бордово-красный


def setup_academic_style():
    """Настройка стилей по стандартам научных публикаций (IEEE / Springer / РАН)."""
    plt.rcParams.update(
        {
            "font.family": "serif",
            "font.serif": ["Times New Roman", "DejaVu Serif", "Liberation Serif"],
            "mathtext.fontset": "cm",
            "font.size": 10,
            "axes.labelsize": 11,
            "axes.titlesize": 11,
            "xtick.labelsize": 9.5,
            "ytick.labelsize": 10,
            "legend.fontsize": 9,
            "legend.edgecolor": "#888888",
            "legend.framealpha": 1.0,
            "xtick.direction": "in",
            "ytick.direction": "in",
            "xtick.top": True,
            "ytick.right": True,
            "axes.edgecolor": "#000000",
            "axes.linewidth": 1.0,
            "grid.color": "#e0e0e0",
            "grid.linestyle": ":",
            "grid.linewidth": 0.8,
            "figure.autolayout": True,
        }
    )


def save_academic_figure(fig, basename: str):
    """Экспорт во все форматы (PDF, EPS, SVG, PNG 600 DPI)."""
    for ext in ["pdf", "eps", "svg", "png"]:
        path = OUTPUT_DIR / f"{basename}.{ext}"
        fig.savefig(path, dpi=600 if ext == "png" else None)
    print(f"[OK] Сохранён: {basename} (pdf, eps, svg, png)")


# -----------------------------------------------------------------------------
# Рис. 1: Последовательная запись Off-heap (эффект скрытого memset в FFM)
# -----------------------------------------------------------------------------
def plot_offheap_write():
    categories = [
        "Аллокация 32 МБ\n+ запись + освобождение",
        "Чистая запись\nв выделенный буфер",
    ]
    unsafe_means = [1186.669, 1189.424]
    unsafe_errs = [10.964, 31.252]

    ffm_means = [2167.177, 1179.679]
    ffm_errs = [35.857, 2.197]

    x = np.arange(len(categories))
    width = 0.34

    fig, ax = plt.subplots(figsize=(6.5, 4.2))

    bars1 = ax.bar(
        x - width / 2,
        unsafe_means,
        width,
        yerr=unsafe_errs,
        capsize=4,
        label="sun.misc.Unsafe",
        color=COLOR_UNSAFE,
        edgecolor="#000000",
        linewidth=0.8,
        error_kw={"elinewidth": 1.0, "ecolor": "#000000"},
        zorder=3,
    )
    bars2 = ax.bar(
        x + width / 2,
        ffm_means,
        width,
        yerr=ffm_errs,
        capsize=4,
        label="FFM API (Arena.ofConfined)",
        color=COLOR_FFM,
        edgecolor="#000000",
        linewidth=0.8,
        hatch="///",
        error_kw={"elinewidth": 1.0, "ecolor": "#000000"},
        zorder=3,
    )

    for bar, err in zip(bars1, unsafe_errs):
        h = bar.get_height()
        ax.text(
            bar.get_x() + bar.get_width() / 2,
            h + err + 45,
            f"{h:.1f}",
            ha="center",
            va="bottom",
            fontsize=8.0,
            fontweight="bold",
        )

    for idx, (bar, err) in enumerate(zip(bars2, ffm_errs)):
        h = bar.get_height()
        suffix = " (1.83×)" if idx == 0 else "\n(1.00×)"
        ax.text(
            bar.get_x() + bar.get_width() / 2,
            h + err + 45,
            f"{h:.1f}{suffix}",
            ha="center",
            va="bottom",
            fontsize=8.0,
            fontweight="bold",
        )

    ax.set_xticks(x)
    ax.set_xticklabels(categories, fontweight="bold")
    ax.set_ylim(0, 2600)
    ax.set_ylabel("Среднее время выполнения, мкс/оп")
    ax.grid(True, axis="y", zorder=0)
    ax.legend(loc="upper right")

    save_academic_figure(fig, "fig1_offheap_write")
    plt.close(fig)


# -----------------------------------------------------------------------------
# Рис. 2: Случайное чтение Off-heap (Unsafe против трех видов Arena)
# -----------------------------------------------------------------------------
def plot_offheap_random_read():
    labels = [
        "sun.misc.\nUnsafe",
        "FFM\n(Confined)",
        "FFM\n(Global)",
        "FFM\n(Shared)",
    ]
    means = [3467.922, 5129.002, 5133.343, 5133.454]
    errs = [7.471, 3.596, 5.109, 4.078]
    colors = [COLOR_UNSAFE, COLOR_FFM, COLOR_FFM, COLOR_FFM]
    hatches = ["", "///", "...", "xxx"]

    x = np.arange(len(labels))
    fig, ax = plt.subplots(figsize=(6.5, 4.2))

    ax.axhline(y=means[0], color="#555555", linestyle="--", linewidth=1.1, zorder=1)

    bars = ax.bar(
        x,
        means,
        width=0.52,
        yerr=errs,
        capsize=4,
        color=colors,
        edgecolor="#000000",
        linewidth=0.8,
        error_kw={"elinewidth": 1.0, "ecolor": "#000000"},
        zorder=3,
    )

    for bar, hatch in zip(bars, hatches):
        if hatch:
            bar.set_hatch(hatch)

    for idx, (bar, err) in enumerate(zip(bars, errs)):
        h = bar.get_height()
        ratio = h / means[0]
        label_txt = f"{h:.0f}" if idx == 0 else f"{h:.0f}\n({ratio:.2f}×)"
        ax.text(
            bar.get_x() + bar.get_width() / 2,
            h + err + 90,
            label_txt,
            ha="center",
            va="bottom",
            fontsize=8.5,
            fontweight="bold",
        )

    ax.set_xticks(x)
    ax.set_xticklabels(labels, fontweight="bold")
    ax.set_ylim(0, 6200)
    ax.set_ylabel("Время 1 млн структур (4 млн чтений), мкс/оп")
    ax.grid(True, axis="y", zorder=0)

    save_academic_figure(fig, "fig2_offheap_random_read")
    plt.close(fig)


# -----------------------------------------------------------------------------
# Рис. 3: Косинусное сходство (n = 1536 float, AVX2 на Intel Core i5-14600KF)
# -----------------------------------------------------------------------------
def plot_vector_cosine():
    labels = [
        "Скалярный\n(C2, heap)",
        "AVX2 1×\n(heap)",
        "AVX2 1×\n(off-heap)",
        "AVX2 2× FMA\n(off-heap)",
        "AVX2 2× FMA\n(heap)",
    ]
    means = [823.046, 133.204, 135.633, 79.993, 76.936]
    errs = [0.090, 0.350, 0.167, 0.021, 0.159]
    colors = [COLOR_SCALAR, COLOR_VECTOR, COLOR_OFFHEAP, COLOR_OFFHEAP, COLOR_UNROLLED]
    hatches = ["", "", "///", "xxx", "xxx"]

    x = np.arange(len(labels))
    fig, ax = plt.subplots(figsize=(7.2, 4.3))

    bars = ax.bar(
        x,
        means,
        width=0.54,
        yerr=errs,
        capsize=4,
        color=colors,
        edgecolor="#000000",
        linewidth=0.8,
        error_kw={"elinewidth": 1.0, "ecolor": "#000000"},
        zorder=3,
    )

    for bar, hatch in zip(bars, hatches):
        if hatch:
            bar.set_hatch(hatch)

    baseline = means[0]
    for idx, (bar, err) in enumerate(zip(bars, errs)):
        h = bar.get_height()
        speedup = baseline / h
        label_txt = f"{h:.2f} нс\n(1.00×)" if idx == 0 else f"{h:.2f} нс\n({speedup:.2f}×)"
        ax.text(
            bar.get_x() + bar.get_width() / 2,
            h + err + 18,
            label_txt,
            ha="center",
            va="bottom",
            fontsize=8.2,
            fontweight="bold",
        )

    ax.set_xticks(x)
    ax.set_xticklabels(labels, fontweight="bold")
    ax.set_ylim(0, 980)
    ax.set_ylabel("Время вычисления, нс/оп")
    ax.grid(True, axis="y", zorder=0)

    save_academic_figure(fig, "fig3_vector_cosine")
    plt.close(fig)


# -----------------------------------------------------------------------------
# Рис. 4: Цена пересечения границы JVM (Java vs сырые опкоды x86-64 через FFM)
# -----------------------------------------------------------------------------
def plot_machine_code():
    labels = [
        "Java\n(inline C2)",
        "Java\n(@DontInline)",
        "FFM x86-64\ncritical(false)",
        "FFM x86-64\n(стандартный)",
    ]
    means = [0.337, 0.692, 1.728, 5.396]
    errs = [0.006, 0.001, 0.020, 0.083]
    colors = [COLOR_SCALAR, COLOR_VECTOR, COLOR_OFFHEAP, COLOR_FFM]
    hatches = ["", "///", "xxx", "..."]

    x = np.arange(len(labels))
    fig, ax = plt.subplots(figsize=(6.5, 4.2))

    bars = ax.bar(
        x,
        means,
        width=0.52,
        yerr=errs,
        capsize=4,
        color=colors,
        edgecolor="#000000",
        linewidth=0.8,
        error_kw={"elinewidth": 1.0, "ecolor": "#000000"},
        zorder=3,
    )

    for bar, hatch in zip(bars, hatches):
        if hatch:
            bar.set_hatch(hatch)

    baseline = means[0]
    for idx, (bar, err) in enumerate(zip(bars, errs)):
        h = bar.get_height()
        ratio = h / baseline
        label_txt = f"{h:.3f} нс\n(1.00×)" if idx == 0 else f"{h:.3f} нс\n({ratio:.2f}×)"
        ax.text(
            bar.get_x() + bar.get_width() / 2,
            h + err + 0.13,
            label_txt,
            ha="center",
            va="bottom",
            fontsize=8.3,
            fontweight="bold",
        )

    ax.set_xticks(x)
    ax.set_xticklabels(labels, fontweight="bold")
    ax.set_ylim(0, 6.6)
    ax.set_ylabel("Время вызова (19 + 23), нс/оп")
    ax.grid(True, axis="y", zorder=0)

    save_academic_figure(fig, "fig4_machine_code")
    plt.close(fig)


def main():
    setup_academic_style()
    OUTPUT_DIR.mkdir(parents=True, exist_ok=True)

    plot_offheap_write()
    plot_offheap_random_read()
    plot_vector_cosine()
    plot_machine_code()

    print(f"\nВсе графики сгенерированы в каталоге '{OUTPUT_DIR}/'.")


if __name__ == "__main__":
    main()
