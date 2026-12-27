import unittest
from threading import Event
from unittest.mock import patch

from narration import batches, blocks, sentences, speech


class NarrationTest(unittest.TestCase):
    def test_sentences(self):
        text = '1. 版本 1.2 已发布。\n2. 分数为 9.5！“还需要补充吗？”需要。'
        self.assertEqual(list(sentences(text)), [
            '1. 版本 1.2 已发布。', '2. 分数为 9.5！', '“还需要补充吗？”', '需要。',
        ])
        self.assertFalse(list(sentences('   \n  ')))
        long = '一' * 45 + '，' + '二' * 90
        parts = list(sentences(long))
        self.assertTrue(all(len(part) <= 72 for part in parts))
        self.assertEqual(''.join(parts), long)

    def test_short_opening_includes_following_sentence(self):
        initial = '我来帮你查一下。打开我的测试活动页面，选择已经报名的活动，就能看到当前的报名状态和公司备注。'
        next_sentence = '如果需要补充信息，可以在问题与建议里查看最新回复。'
        self.assertEqual(list(batches(sentences(initial + next_sentence))), [initial, next_sentence])
        self.assertEqual(list(batches(sentences('好的。'))), ['好的。'])
        self.assertEqual(list(batches(sentences('第一步\n第二步'))), ['第一步。第二步'])

    def test_batches_preserve_content_and_order(self):
        text = '好的。' + '一' * 30 + '，' + '二' * 24 + '。' + '版本 1.2 已发布。' * 7
        parts = list(batches(sentences(text)))
        self.assertEqual(''.join(parts), text)
        self.assertTrue(parts[0].endswith('，'))
        self.assertTrue(all(0 < len(part) <= 72 for part in parts))

    def test_no_gap_or_lost_tail_between_sentences(self):
        self.assertEqual(list(blocks([b'a', b'bcdefgh', b'ijklmn'], 4)),
                         [b'abcd', b'efgh', b'ijkl', b'mn'])
        self.assertEqual(list(blocks([b'abcd'], 4)), [b'abcd'])

    def test_parallel_start_and_one_lookahead(self):
        first, second = Event(), Event()
        calls = []

        def synthesize(item):
            calls.append(item)
            if item == 1:
                first.set()
            if item == 2:
                second.set()
            return item

        with patch('narration.synthesize', synthesize):
            def prepare_model():
                self.assertTrue(first.wait(2))
                self.assertTrue(second.wait(2), "second TTS must not wait for model warm-up")

            chunks = speech([1, 2, 3], prepare_model)
            self.assertEqual(next(chunks), 1)
            self.assertEqual(calls, [1, 2])
            self.assertEqual(list(chunks), [2, 3])


if __name__ == '__main__':
    unittest.main()
