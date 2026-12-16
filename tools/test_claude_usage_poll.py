import datetime
import unittest
import zoneinfo

from claude_usage_poll import parse


def epoch(*args):
    return int(datetime.datetime(*args, tzinfo=zoneinfo.ZoneInfo("Asia/Seoul")).timestamp())


class ParseTest(unittest.TestCase):
    def test_reads_both_windows(self):
        report = (
            "Current session: 8% used · 2h 23m of 5h · resets Dec 16, 4:50pm (Asia/Seoul)\n"
            "Current week (all models): 13% used · day 2 of 7 · resets Dec 22, 10am (Asia/Seoul)\n"
        )
        result = parse(report, epoch(2026, 12, 16, 14, 0))
        self.assertEqual({"used_percentage": 8.0, "resets_at": epoch(2026, 12, 16, 16, 50)}, result["five_hour"])
        self.assertEqual({"used_percentage": 13.0, "resets_at": epoch(2026, 12, 22, 10, 0)}, result["seven_day"])

    def test_reset_in_the_next_year(self):
        report = "Current session: 1% used · resets Jan 1, 2am (Asia/Seoul)"
        result = parse(report, epoch(2026, 12, 31, 23, 0))
        self.assertEqual(epoch(2027, 1, 1, 2, 0), result["five_hour"]["resets_at"])

    def test_unknown_report_is_an_error(self):
        with self.assertRaises(ValueError):
            parse("Something else", 0)


if __name__ == "__main__":
    unittest.main()
