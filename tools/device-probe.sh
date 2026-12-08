#!/usr/bin/env bash
# Dalbit device probe: capture playback logs over adb or analyze a saved log.
#
# Usage:
#   tools/device-probe.sh                live capture (adb logcat)
#   tools/device-probe.sh --out <log>    live capture, also saved to <log>
#   tools/device-probe.sh --file <log>   analyze a saved log
set -eu

usage() {
    cat <<'EOF'
사용법: tools/device-probe.sh [옵션]
  (옵션 없음)         DalbitMpv·DalbitAudio·DalbitSidecars 로그를 실시간 수집
  --out <파일>        실시간 수집하며 파일로도 저장 (Ctrl-C로 종료)
  --file <로그>       저장된 로그 분석: probe 이벤트 지연, 드롭 카운터,
                      오디오 포커스 요청/해제, 스트림 토큰 노출, 수동 체크리스트
  -h, --help          이 도움말
EOF
}

collect() {
    out=$1
    if [ -n "$out" ]; then
        adb logcat -v threadtime -s DalbitMpv DalbitAudio DalbitSidecars | tee "$out"
    else
        adb logcat -v threadtime -s DalbitMpv DalbitAudio DalbitSidecars
    fi
}

analyze() {
    file=$1
    if [ ! -f "$file" ]; then
        echo "로그 파일이 없습니다: $file" >&2
        exit 1
    fi
    awk -f /dev/stdin "$file" <<'AWK'
function strip_event(s) {
    while (substr(s, 1, 6) == "event=") s = substr(s, 7)
    return s
}

# --- collect ---
{
    line = $0
    sub(/\r$/, "", line)

    if (index(line, "127.0.0.1:8920/") > 0) {
        token_hits++
        if (token_hits == 1) token_first = line
    }

    if (index(line, "probe boot-ns=") > 0) {
        p = line
        sub(/.*probe boot-ns=/, "", p)
        ns = p + 0
        at = index(p, "event=")
        if (at > 0) {
            ev = strip_event(substr(p, at + 6))
            if (ev == "loadfile-submit") {
                seq++
                seq_start[seq] = ns
            } else if (seq > 0 && seen[seq, ev] == 0) {
                seen[seq, ev] = 1
                ev_ns[seq, ev] = ns
            }
        }
    } else if (index(line, "stats position=") > 0) {
        s = line
        sub(/.*stats position=/, "", s)
        pos = s + 0
        dec = -1
        vo = -1
        if (match(s, /decoder-drops=[-0-9]+/)) {
            t = substr(s, RSTART, RLENGTH)
            sub(/decoder-drops=/, "", t)
            dec = t + 0
        }
        if (match(s, /vo-drops=[-0-9]+/)) {
            t = substr(s, RSTART, RLENGTH)
            sub(/vo-drops=/, "", t)
            vo = t + 0
        }
        sess = seq
        any_stats[sess] = 1
        if (pos < 3.0) win = "cold"
        else if (pos <= 123.0) win = "steady"
        else win = ""
        if (win != "") {
            count[sess, win]++
            if (dec >= 0) {
                if (!has[sess, win, "decoder-drops"]) {
                    has[sess, win, "decoder-drops"] = 1
                    first[sess, win, "decoder-drops"] = dec
                }
                last[sess, win, "decoder-drops"] = dec
            }
            if (vo >= 0) {
                if (!has[sess, win, "vo-drops"]) {
                    has[sess, win, "vo-drops"] = 1
                    first[sess, win, "vo-drops"] = vo
                }
                last[sess, win, "vo-drops"] = vo
            }
        }
    } else if (index(line, "DalbitAudio") > 0) {
        if (index(line, "request granted=") > 0 || index(line, "abandon") > 0 ||
            index(line, "change=") > 0) {
            audio_count++
            audio[audio_count] = line
        }
    }
}

# --- report ---
END {
    print "== probe 이벤트 (loadfile-submit 기준) =="
    if (seq == 0) {
        print "  probe boot-ns 줄이 없습니다 (Release 빌드는 probe 로그를 남기지 않습니다)"
    }
    split("file-loaded video-reconfig playback-restart", order, " ")
    for (i = 1; i <= seq; i++) {
        printf "  seq %d  loadfile-submit  boot-ns=%.0f\n", i, seq_start[i]
        prev = seq_start[i]
        ordered = 1
        for (k = 1; k <= 3; k++) {
            ev = order[k]
            if (seen[i, ev]) {
                t = ev_ns[i, ev]
                if (t < prev) ordered = 0
                printf "         %-17s +%9.1f ms\n", ev, (t - seq_start[i]) / 1000000.0
                prev = t
            } else {
                printf "         %-17s 없음\n", ev
            }
        }
        if (!ordered) print "         경고: 이벤트 시각이 순서와 다릅니다"
    }

    print ""
    print "== 드롭 카운터 =="
    found = 0
    for (i = 0; i <= seq; i++) {
        if (!any_stats[i]) continue
        found = 1
        printf "  세션 %d\n", i
        split("cold steady", wins, " ")
        for (w = 1; w <= 2; w++) {
            win = wins[w]
            label = (win == "cold") ? "cold-start (position < 3초)" : "steady-state (position 3~123초)"
            if (!count[i, win]) {
                printf "    %s: 표본 없음\n", label
                continue
            }
            printf "    %s: 표본 %d\n", label, count[i, win]
            split("decoder-drops vo-drops", counters, " ")
            for (c = 1; c <= 2; c++) {
                name = counters[c]
                if (!has[i, win, name]) {
                    printf "      %-14s 측정 불가\n", name
                    continue
                }
                # Counters start at 0 on load, so the first cold sample is drops too.
                if (win == "cold") {
                    base = 0
                    base_note = "0 기준"
                } else if (has[i, "cold", name]) {
                    base = last[i, "cold", name]
                    base_note = "cold 마지막 표본 기준"
                } else {
                    base = first[i, win, name]
                    base_note = "steady 첫 표본 기준"
                }
                delta = last[i, win, name] - base
                if (delta < 0) {
                    printf "      %-14s %d → %d (카운터 감소: 재로드로 초기화됨, %s)\n", name, base, last[i, win, name], base_note
                } else {
                    printf "      %-14s +%d  (%d → %d, %s)\n", name, delta, base, last[i, win, name], base_note
                }
            }
        }
    }
    if (!found) print "  stats 줄이 없습니다 (Release 빌드는 stats 로그를 남기지 않습니다)"

    print ""
    print "== DalbitAudio 포커스 요청/해제 =="
    if (audio_count == 0) print "  해당 줄이 없습니다"
    for (i = 1; i <= audio_count; i++) print "  " audio[i]

    print ""
    print "== 보안 =="
    if (token_hits > 0) {
        printf "  경고: 스트림 URL(127.0.0.1:8920/)이 %d줄에 있습니다. Release 빌드에서 토큰이 노출되지 않는지 확인하세요.\n", token_hits
        print "  첫 줄: " token_first
    } else {
        print "  스트림 URL 흔적 없음"
    }

    print ""
    print "== 실기기 수동 체크리스트 (기획서 0절) =="
    print "  1단계"
    print "  [ ] 볼륨 200%"
    print "  [ ] 화면비율 3종 즉시 반영"
    print "  [ ] 앱 강제 종료 뒤 10초 안쪽 위치 복원"
    print "  [ ] 끝까지 본 영상의 처음부터 재생"
    print "  [ ] 홈 복귀 뒤 다른 영상 자동 재생"
    print "  [ ] 파일 관리자에서 \"달빛으로 열기\""
    print "  NAS 2단계"
    print "  [ ] Tailscale·LAN에서 서버 등록 후 폴더 탐색"
    print "  [ ] 1080p MKV 재생·탐색이 끊기지 않는지"
    print "  [ ] 한글·공백 파일명"
    print "  [ ] SMB 자막 자동 연결·인코딩 변경"
    print "  [ ] fonts/ 폰트 ASS"
    print "  [ ] ⏭로 다음 화"
    print "  [ ] 앱 강제 종료 뒤 SMB 이어보기"
}
AWK
}

case "${1:-}" in
    --file)
        if [ $# -ne 2 ]; then
            echo "--file 뒤에 로그 파일 경로가 필요합니다" >&2
            exit 2
        fi
        analyze "$2"
        ;;
    --out)
        if [ $# -ne 2 ]; then
            echo "--out 뒤에 저장할 파일 경로가 필요합니다" >&2
            exit 2
        fi
        collect "$2"
        ;;
    -h|--help)
        usage
        ;;
    "")
        collect ""
        ;;
    *)
        echo "알 수 없는 옵션: $1" >&2
        usage >&2
        exit 2
        ;;
esac
