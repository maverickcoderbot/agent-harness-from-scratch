package library;

import java.util.ArrayList;
import java.util.List;

/** The library's in-memory catalog. Seed data is at the bottom of this file. */
public class Catalog {
    private final List<Book> books = new ArrayList<>();

    public Catalog() {
        seed();
    }

    public int size() {
        return books.size();
    }

    public List<Book> findByTitle(String query) {
        if (query == null || query.isBlank()) return List.of();
        String q = query.toLowerCase();
        List<Book> results = new ArrayList<>();
        for (Book b : books) {
            if (b.title().toLowerCase().contains(q)) results.add(b);
        }
        return results;
    }

    public List<Book> findByAuthor(String query) {
        if (query == null || query.isBlank()) return List.of();
        String q = query.toLowerCase();
        List<Book> results = new ArrayList<>();
        for (Book b : books) {
            if (b.author().toLowerCase().contains(q)) results.add(b);
        }
        return results;
    }

    public List<Book> publishedBetween(int from, int to) {
        List<Book> results = new ArrayList<>();
        for (Book b : books) {
            if (b.year() >= from && b.year() <= to) results.add(b);
        }
        return results;
    }

    public Book byIsbn(String isbn) {
        for (Book b : books) {
            if (b.isbn().equals(isbn)) return b;
        }
        return null;
    }

    private void add(String isbn, String title, String author, int year) {
        books.add(new Book(isbn, title, author, year));
    }

    private void seed() {
        add("978-0-1000-2000-0", "Pride and Prejudice", "Jane Austen", 1813);
        add("978-0-1007-2013-1", "Sense and Sensibility", "Jane Austen", 1811);
        add("978-0-1014-2026-2", "Emma", "Jane Austen", 1815);
        add("978-0-1021-2039-3", "Persuasion", "Jane Austen", 1817);
        add("978-0-1028-2052-4", "Northanger Abbey", "Jane Austen", 1817);
        add("978-0-1035-2065-5", "Mansfield Park", "Jane Austen", 1814);
        add("978-0-1042-2078-6", "Jane Eyre", "Charlotte Bronte", 1847);
        add("978-0-1049-2091-7", "Villette", "Charlotte Bronte", 1853);
        add("978-0-1056-2104-8", "Wuthering Heights", "Emily Bronte", 1847);
        add("978-0-1063-2117-9", "Agnes Grey", "Anne Bronte", 1847);
        add("978-0-1070-2130-0", "Frankenstein", "Mary Shelley", 1818);
        add("978-0-1077-2143-1", "Dracula", "Bram Stoker", 1897);
        add("978-0-1084-2156-2", "Moby-Dick", "Herman Melville", 1851);
        add("978-0-1091-2169-3", "Bartleby, the Scrivener", "Herman Melville", 1853);
        add("978-0-1098-2182-4", "The Scarlet Letter", "Nathaniel Hawthorne", 1850);
        add("978-0-1105-2195-5", "The House of the Seven Gables", "Nathaniel Hawthorne", 1851);
        add("978-0-1112-2208-6", "Little Women", "Louisa May Alcott", 1868);
        add("978-0-1119-2221-7", "Great Expectations", "Charles Dickens", 1861);
        add("978-0-1126-2234-8", "Oliver Twist", "Charles Dickens", 1838);
        add("978-0-1133-2247-9", "David Copperfield", "Charles Dickens", 1850);
        add("978-0-1140-2260-0", "Bleak House", "Charles Dickens", 1853);
        add("978-0-1147-2273-1", "Hard Times", "Charles Dickens", 1854);
        add("978-0-1154-2286-2", "A Tale of Two Cities", "Charles Dickens", 1859);
        add("978-0-1161-2299-3", "A Christmas Carol", "Charles Dickens", 1843);
        add("978-0-1168-2312-4", "Middlemarch", "George Eliot", 1872);
        add("978-0-1175-2325-5", "Silas Marner", "George Eliot", 1861);
        add("978-0-1182-2338-6", "The Mill on the Floss", "George Eliot", 1860);
        add("978-0-1189-2351-7", "Adam Bede", "George Eliot", 1859);
        add("978-0-1196-2364-8", "Vanity Fair", "William Makepeace Thackeray", 1848);
        add("978-0-1203-2377-9", "Tess of the d'Urbervilles", "Thomas Hardy", 1891);
        add("978-0-1210-2390-0", "Far from the Madding Crowd", "Thomas Hardy", 1874);
        add("978-0-1217-2403-1", "Jude the Obscure", "Thomas Hardy", 1895);
        add("978-0-1224-2416-2", "The Return of the Native", "Thomas Hardy", 1878);
        add("978-0-1231-2429-3", "The Mayor of Casterbridge", "Thomas Hardy", 1886);
        add("978-0-1238-2442-4", "Alice's Adventures in Wonderland", "Lewis Carroll", 1865);
        add("978-0-1245-2455-5", "Through the Looking-Glass", "Lewis Carroll", 1871);
        add("978-0-1252-2468-6", "Treasure Island", "Robert Louis Stevenson", 1883);
        add("978-0-1259-2481-7", "Kidnapped", "Robert Louis Stevenson", 1886);
        add("978-0-1266-2494-8", "Strange Case of Dr Jekyll and Mr Hyde", "Robert Louis Stevenson", 1886);
        add("978-0-1273-2507-9", "The Picture of Dorian Gray", "Oscar Wilde", 1890);
        add("978-0-1280-2520-0", "The Importance of Being Earnest", "Oscar Wilde", 1895);
        add("978-0-1287-2533-1", "The Time Machine", "H. G. Wells", 1895);
        add("978-0-1294-2546-2", "The War of the Worlds", "H. G. Wells", 1898);
        add("978-0-1301-2559-3", "The Invisible Man", "H. G. Wells", 1897);
        add("978-0-1308-2572-4", "The Island of Doctor Moreau", "H. G. Wells", 1896);
        add("978-0-1315-2585-5", "Heart of Darkness", "Joseph Conrad", 1899);
        add("978-0-1322-2598-6", "Lord Jim", "Joseph Conrad", 1900);
        add("978-0-1329-2611-7", "Nostromo", "Joseph Conrad", 1904);
        add("978-0-1336-2624-8", "The Secret Agent", "Joseph Conrad", 1907);
        add("978-0-1343-2637-9", "Adventures of Huckleberry Finn", "Mark Twain", 1884);
        add("978-0-1350-2650-0", "The Adventures of Tom Sawyer", "Mark Twain", 1876);
        add("978-0-1357-2663-1", "A Connecticut Yankee in King Arthur's Court", "Mark Twain", 1889);
        add("978-0-1364-2676-2", "The Prince and the Pauper", "Mark Twain", 1881);
        add("978-0-1371-2689-3", "The Red Badge of Courage", "Stephen Crane", 1895);
        add("978-0-1378-2702-4", "The Call of the Wild", "Jack London", 1903);
        add("978-0-1385-2715-5", "White Fang", "Jack London", 1906);
        add("978-0-1392-2728-6", "The Sea-Wolf", "Jack London", 1904);
        add("978-0-1399-2741-7", "The Awakening", "Kate Chopin", 1899);
        add("978-0-1406-2754-8", "Uncle Tom's Cabin", "Harriet Beecher Stowe", 1852);
        add("978-0-1413-2767-9", "The Last of the Mohicans", "James Fenimore Cooper", 1826);
        add("978-0-1420-2780-0", "Walden", "Henry David Thoreau", 1854);
        add("978-0-1427-2793-1", "Leaves of Grass", "Walt Whitman", 1855);
        add("978-0-1434-2806-2", "The Portrait of a Lady", "Henry James", 1881);
        add("978-0-1441-2819-3", "The Turn of the Screw", "Henry James", 1898);
        add("978-0-1448-2832-4", "Washington Square", "Henry James", 1880);
        add("978-0-1455-2845-5", "The Age of Innocence", "Edith Wharton", 1920);
        add("978-0-1462-2858-6", "The House of Mirth", "Edith Wharton", 1905);
        add("978-0-1469-2871-7", "Ethan Frome", "Edith Wharton", 1911);
        add("978-0-1476-2884-8", "My Antonia", "Willa Cather", 1918);
        add("978-0-1483-2897-9", "O Pioneers!", "Willa Cather", 1913);
        add("978-0-1490-2910-0", "The Count of Monte Cristo", "Alexandre Dumas", 1844);
        add("978-0-1497-2923-1", "The Three Musketeers", "Alexandre Dumas", 1844);
        add("978-0-1504-2936-2", "Les Miserables", "Victor Hugo", 1862);
        add("978-0-1511-2949-3", "The Hunchback of Notre-Dame", "Victor Hugo", 1831);
        add("978-0-1518-2962-4", "Madame Bovary", "Gustave Flaubert", 1856);
        add("978-0-1525-2975-5", "Twenty Thousand Leagues Under the Seas", "Jules Verne", 1870);
        add("978-0-1532-2988-6", "Around the World in Eighty Days", "Jules Verne", 1872);
        add("978-0-1539-3001-7", "Journey to the Center of the Earth", "Jules Verne", 1864);
        add("978-0-1546-3014-8", "Crime and Punishment", "Fyodor Dostoevsky", 1866);
        add("978-0-1553-3027-9", "The Brothers Karamazov", "Fyodor Dostoevsky", 1880);
        add("978-0-1560-3040-0", "The Idiot", "Fyodor Dostoevsky", 1869);
        add("978-0-1567-3053-1", "Notes from Underground", "Fyodor Dostoevsky", 1864);
        add("978-0-1574-3066-2", "Anna Karenina", "Leo Tolstoy", 1878);
        add("978-0-1581-3079-3", "War and Peace", "Leo Tolstoy", 1869);
        add("978-0-1588-3092-4", "The Death of Ivan Ilyich", "Leo Tolstoy", 1886);
        add("978-0-1595-3105-5", "Fathers and Sons", "Ivan Turgenev", 1862);
        add("978-0-1602-3118-6", "Dead Souls", "Nikolai Gogol", 1842);
        add("978-0-1609-3131-7", "Don Quixote", "Miguel de Cervantes", 1605);
        add("978-0-1616-3144-8", "Robinson Crusoe", "Daniel Defoe", 1719);
        add("978-0-1623-3157-9", "Gulliver's Travels", "Jonathan Swift", 1726);
        add("978-0-1630-3170-0", "Tristram Shandy", "Laurence Sterne", 1759);
        add("978-0-1637-3183-1", "Tom Jones", "Henry Fielding", 1749);
        add("978-0-1644-3196-2", "Candide", "Voltaire", 1759);
        add("978-0-1651-3209-3", "The Sorrows of Young Werther", "Johann Wolfgang von Goethe", 1774);
        add("978-0-1658-3222-4", "Ivanhoe", "Walter Scott", 1819);
        add("978-0-1665-3235-5", "Rob Roy", "Walter Scott", 1817);
        add("978-0-1672-3248-6", "The Moonstone", "Wilkie Collins", 1868);
        add("978-0-1679-3261-7", "The Woman in White", "Wilkie Collins", 1859);
        add("978-0-1686-3274-8", "North and South", "Elizabeth Gaskell", 1855);
        add("978-0-1693-3287-9", "Cranford", "Elizabeth Gaskell", 1853);
        add("978-0-1700-3300-0", "The Hound of the Baskervilles", "Arthur Conan Doyle", 1902);
        add("978-0-1707-3313-1", "A Study in Scarlet", "Arthur Conan Doyle", 1887);
        add("978-0-1714-3326-2", "The Sign of the Four", "Arthur Conan Doyle", 1890);
        add("978-0-1721-3339-3", "The Jungle Book", "Rudyard Kipling", 1894);
        add("978-0-1728-3352-4", "Kim", "Rudyard Kipling", 1901);
        add("978-0-1735-3365-5", "Peter Pan", "J. M. Barrie", 1911);
        add("978-0-1742-3378-6", "The Wonderful Wizard of Oz", "L. Frank Baum", 1900);
        add("978-0-1749-3391-7", "Anne of Green Gables", "L. M. Montgomery", 1908);
        add("978-0-1756-3404-8", "The Secret Garden", "Frances Hodgson Burnett", 1911);
        add("978-0-1763-3417-9", "A Little Princess", "Frances Hodgson Burnett", 1905);
        add("978-0-1770-3430-0", "Black Beauty", "Anna Sewell", 1877);
        add("978-0-1777-3443-1", "The Wind in the Willows", "Kenneth Grahame", 1908);
        add("978-0-1784-3456-2", "Heidi", "Johanna Spyri", 1881);
        add("978-0-1791-3469-3", "Pinocchio", "Carlo Collodi", 1883);
        add("978-0-1798-3482-4", "Howards End", "E. M. Forster", 1910);
        add("978-0-1805-3495-5", "A Room with a View", "E. M. Forster", 1908);
        add("978-0-1812-3508-6", "Sons and Lovers", "D. H. Lawrence", 1913);
        add("978-0-1819-3521-7", "Dubliners", "James Joyce", 1914);
        add("978-0-1826-3534-8", "The Good Soldier", "Ford Madox Ford", 1915);
        add("978-0-1833-3547-9", "The Thirty-Nine Steps", "John Buchan", 1915);
        add("978-0-1840-3560-0", "Of Human Bondage", "W. Somerset Maugham", 1915);
        add("978-0-1847-3573-1", "The Metamorphosis", "Franz Kafka", 1915);
        add("978-0-1854-3586-2", "Herland", "Charlotte Perkins Gilman", 1915);
        add("978-0-1861-3599-3", "The Prophet", "Kahlil Gibran", 1923);
        add("978-0-1868-3612-4", "The Great Gatsby", "F. Scott Fitzgerald", 1925);
        add("978-0-1875-3625-5", "Mrs Dalloway", "Virginia Woolf", 1925);
        add("978-0-1882-3638-6", "The Trial", "Franz Kafka", 1925);
        add("978-0-1889-3651-7", "Siddhartha", "Hermann Hesse", 1922);
        add("978-0-1896-3664-8", "Babbitt", "Sinclair Lewis", 1922);
    }
}
