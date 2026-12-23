import tempfile
import unittest
from pathlib import Path
from zira.personal_memory import PersonalMemory

class PersonalMemoryTests(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.memory = PersonalMemory(str(Path(self.tmp.name) / 'memory.sqlite3'))
    def tearDown(self): self.tmp.cleanup()
    def test_save_list_search_and_delete(self):
        item = self.memory.save('Zira should help manage NEXORON product projects', 'work', ['zira', 'projects'])
        self.assertEqual(self.memory.get(item['id'])['fact'], 'Zira should help manage NEXORON product projects')
        self.assertEqual(len(self.memory.list('work')), 1)
        self.assertEqual(self.memory.search('NEXORON projects')[0]['id'], item['id'])
        self.assertTrue(self.memory.delete(item['id']))
        self.assertIsNone(self.memory.get(item['id']))
    def test_empty_fact_rejected(self):
        with self.assertRaises(ValueError): self.memory.save('   ')
    def test_length_limit(self):
        with self.assertRaises(ValueError): self.memory.save('x' * 2001)

if __name__ == '__main__': unittest.main()
