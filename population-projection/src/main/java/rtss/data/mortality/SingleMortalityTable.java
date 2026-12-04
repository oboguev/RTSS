package rtss.data.mortality;

import java.util.HashMap;
import java.util.Map;

import rtss.data.curves.InterpolateYearlyToDailyAsValuePreservingMonotoneCurve;
import rtss.data.population.struct.Population;
import rtss.util.FastUUID;
import rtss.util.Util;

/*
 * Таблица смертности для одного вида местности (URBAN, RURAL или TOTAL) 
 * и одного пола (MALE, FEMALE или BOTH).
 */
public class SingleMortalityTable
{
    private Map<Integer, MortalityInfo> m = new HashMap<>();
    private boolean sealed = false;
    public static final int MAX_AGE = Population.MAX_AGE;
    public static final int DAYS_PER_YEAR = 365;

    private SingleMortalityTable()
    {
        source = "unknown";
    }

    public MortalityInfo get(int age) throws Exception
    {
        MortalityInfo mi = m.get(age);
        if (mi == null)
            throw new Exception("Missing mortality table data");
        return mi;
    }

    /*****************************************************************************************************/

    public SingleMortalityTable(String path) throws Exception
    {
        load(path);
    }

    private void load(String path) throws Exception
    {
        checkWritable();

        this.source = path;

        String rdata = Util.loadResource(path);
        rdata = rdata.replace("\r\n", "\n");
        String[] lines = rdata.split("\n");

        // Parse the column layout from the last comment line before data
        Map<String, Integer> columnMap = null;

        for (String line : lines)
        {
            char unicode_feff = '\uFEFF';
            line = line.replace("" + unicode_feff, "");

            // Check if this is a comment line
            int k = line.indexOf('#');
            if (k != -1)
            {
                // Extract the comment part to check if it's a column layout descriptor
                String comment = line.substring(k + 1).trim();
                if (comment.contains("x,") && (comment.contains("lx,") || comment.contains("l\u0445,")))
                {
                    // This is a column layout line, parse it
                    columnMap = parseColumnLayout(comment);
                }
                // Remove comment from the line
                line = line.substring(0, k);
            }

            line = line.replace("\t", " ").replaceAll(" +", " ").trim();
            if (line.length() == 0)
                continue;

            // If we reach data without finding a column layout, use default
            if (columnMap == null)
            {
                columnMap = getDefaultColumnLayout();
            }

            String[] el = line.split(" ");

            // Validate that we have the required minimum fields
            if (el.length < 6)
                throw new Exception("Invalid format of mortality table: expected at least 6 columns, got " + el.length);

            MortalityInfo mi = new MortalityInfo();

            // Parse required fields (must be present and in this order at the start)
            mi.x = asInt(el[columnMap.get("x")]);
            mi.lx = asInt(el[columnMap.get("lx")]);
            mi.dx = asInt(el[columnMap.get("dx")]);
            mi.qx = asDouble(el[columnMap.get("qx")]);
            mi.px = asDouble(el[columnMap.get("px")]);
            mi.ex = asDouble(el[columnMap.get("ex")]);

            // Parse optional fields
            if (columnMap.containsKey("Lx") && columnMap.get("Lx") < el.length)
                mi.Lx = asDouble(el[columnMap.get("Lx")]);
            else
                mi.Lx = null;

            if (columnMap.containsKey("Tx") && columnMap.get("Tx") < el.length)
                mi.Tx = asDouble(el[columnMap.get("Tx")]);
            else
                mi.Tx = null;

            if (columnMap.containsKey("Vx") && columnMap.get("Vx") < el.length)
                mi.Vx = asDouble(el[columnMap.get("Vx")]);
            else
                mi.Vx = null;

            if (mi.x < 0 || mi.x > MAX_AGE)
                throw new Exception("Invalid data in mortality table");

            if (m.containsKey(mi.x))
                throw new Exception("Duplicate entries in mortality table " + path + ", age = " + mi.x);

            m.put(mi.x, mi);
        }

        for (int age = 0; age <= MAX_AGE; age++)
        {
            if (!m.containsKey(age))
                throw new Exception("Mising entry in mortality table");
        }

        validate();
    }

    private Map<String, Integer> parseColumnLayout(String layoutLine) throws Exception
    {
        Map<String, Integer> columnMap = new HashMap<>();

        // Remove extra spaces and split by comma
        String[] columns = layoutLine.replace(" ", "").split(",");

        for (int i = 0; i < columns.length; i++)
        {
            String col = columns[i].trim();

            // Normalize Cyrillic characters to Latin equivalents
            col = col.replace("\u0445", "x"); // Cyrillic '\u0445' to Latin 'x'

            // Map recognized column names to their positions
            if (col.equals("x") || col.equals("lx") || col.equals("dx") ||
                col.equals("qx") || col.equals("px") || col.equals("ex") ||
                col.equals("Lx") || col.equals("Tx") || col.equals("Vx"))
            {
                columnMap.put(col, i);
            }
        }

        // Validate that required fields are present
        String[] required = { "x", "lx", "dx", "qx", "px", "ex" };
        for (String field : required)
        {
            if (!columnMap.containsKey(field))
                throw new Exception("Column layout missing required field: " + field);
        }

        // Validate that first 5 columns are in the required order
        if (columnMap.get("x") != 0 || columnMap.get("lx") != 1 ||
            columnMap.get("dx") != 2 || columnMap.get("qx") != 3 ||
            columnMap.get("px") != 4)
        {
            throw new Exception("First five columns must be: x, lx, dx, qx, px (in this order)");
        }

        return columnMap;
    }

    private Map<String, Integer> getDefaultColumnLayout()
    {
        Map<String, Integer> columnMap = new HashMap<>();
        columnMap.put("x", 0);
        columnMap.put("lx", 1);
        columnMap.put("dx", 2);
        columnMap.put("qx", 3);
        columnMap.put("px", 4);
        columnMap.put("Lx", 5);
        columnMap.put("Tx", 6);
        columnMap.put("ex", 7);
        return columnMap;
    }

    public void validate() throws Exception
    {
        /*
         * Tables do have minor inconsistencies, so we'll allow some tolerance margin
         */
        for (int age = 0; age <= MAX_AGE; age++)
        {
            MortalityInfo mi = get(age);

            if (mi.qx > 1.0)
                throw new Exception("qx > 1");

            Util.checkValidNonNegative(mi.px);
            Util.checkValidNonNegative(mi.qx);
            Util.checkValidNonNegative(mi.dx);
            Util.checkValidNonNegative(mi.ex);
            Util.checkValidNonNegative(mi.lx);

            // Only validate optional fields if they are present
            if (mi.Lx != null)
                Util.checkValidNonNegative(mi.Lx);
            if (mi.Tx != null)
                Util.checkValidNonNegative(mi.Tx);

            check_eq(String.format("px+qx for age %d px = %f, qx = %f", age, mi.px, mi.qx),
                     mi.px + mi.qx, 1.0, 0.011);
            if (Math.abs(Math.round(mi.lx * mi.qx) - mi.dx) > 2)
                inconsistent("lx * qx - dx for age " + age);

            if (age != MAX_AGE)
            {
                MortalityInfo mi2 = get(age + 1);
                if (Util.False && Math.abs(mi.lx - mi.dx - mi2.lx) > 2)
                    inconsistent("lx - dx - lx_net for age " + age);
            }
        }
    }

    @SuppressWarnings("unused")
    private void check_eq(String what, double a, double b) throws Exception
    {
        check_eq(what, a, b, 0.00001);
    }

    private void check_eq(String what, double a, double b, double diff) throws Exception
    {
        if (Util.differ(a, b, diff))
        {
            inconsistent(what + " differ by " + (a - b));
        }
    }

    private void inconsistent(String what) throws Exception
    {
        String msg = "Inconsistent mortality table in " + source + ": " + what;
        // Util.err(msg);
        throw new Exception(msg);
    }

    private int asInt(String s)
    {
        return Integer.parseInt(s.replace(",", ""));
    }

    private double asDouble(String s)
    {
        return Double.parseDouble(s.replace(",", ""));
    }

    /*****************************************************************************************************/

    static SingleMortalityTable interpolate(SingleMortalityTable mt1, SingleMortalityTable mt2, double weight) throws Exception
    {
        SingleMortalityTable smt = new SingleMortalityTable();
        smt.source = String.format("interpolated between %s [%f] and %s [%f]", mt1.source, 1 - weight, mt2.source, weight);
        smt.do_interpolate(mt1, mt2, weight);
        return smt;
    }

    private void do_interpolate(SingleMortalityTable mt1, SingleMortalityTable mt2, double weight) throws Exception
    {
        if (weight < 0 || weight > 1)
            throw new Exception("Incorrect interpolation weight");

        double w1 = 1 - weight;
        double w2 = weight;

        for (int age = 0; age <= MAX_AGE; age++)
        {
            MortalityInfo mi1 = mt1.get(age);
            MortalityInfo mi2 = mt2.get(age);
            MortalityInfo mi = new MortalityInfo();

            mi.px = w1 * mi1.px + w2 * mi2.px;
            mi.qx = 1.0 - mi.px;
            mi.lx = w1 * mi1.lx + w2 * mi2.lx;
            mi.dx = w1 * mi1.dx + w2 * mi2.dx;

            // Interpolate optional fields only if present in both tables
            if (mi1.Lx != null && mi2.Lx != null)
                mi.Lx = w1 * mi1.Lx + w2 * mi2.Lx;
            else
                mi.Lx = null;

            if (mi1.Tx != null && mi2.Tx != null)
                mi.Tx = w1 * mi1.Tx + w2 * mi2.Tx;
            else
                mi.Tx = null;

            mi.ex = w1 * mi1.ex + w2 * mi2.ex;

            m.put(age, mi);
        }
    }

    /*****************************************************************************************************/

    static SingleMortalityTable interpolate(SingleMortalityTable mt1, SingleMortalityTable mt2, int toAge, double weight) throws Exception
    {
        if (weight < 0 || weight > 1)
            throw new Exception("Incorrect interpolation weight");

        double w1 = 1 - weight;
        double w2 = weight;

        double[] qx1 = mt1.qx();
        double[] qx2 = mt2.qx();

        double[] qx = Util.dup(qx1);
        for (int age = 0; age <= toAge; age++)
            qx[age] = w1 * qx1[age] + w2 * qx2[age];

        String source = String.format("interpolated between %s [%f] and %s [%f] for ages 0-%d", mt1.source, w1, mt2.source, w2, toAge);

        return from_qx(source, qx);
    }

    /*****************************************************************************************************/

    public double[] qx() throws Exception
    {
        double[] v = new double[MAX_AGE + 1];
        for (int age = 0; age <= MAX_AGE; age++)
        {
            v[age] = get(age).qx;
        }
        return v;
    }

    public double[] px() throws Exception
    {
        double[] v = new double[MAX_AGE + 1];
        for (int age = 0; age <= MAX_AGE; age++)
        {
            v[age] = get(age).px;
        }
        return v;
    }

    public double[] lx() throws Exception
    {
        double[] v = new double[MAX_AGE + 1];
        for (int age = 0; age <= MAX_AGE; age++)
        {
            v[age] = get(age).lx;
        }
        return v;
    }

    /*****************************************************************************************************/

    /*
     * Вычислить таблицу из массива qx.
     * 
     * Сначала мы вычисляем (x, qx, px, lx, dx), затем (Lx, Tx и ex).
     * 
     * Lx для возрастов 5-100 расчитан по формуле из
     *     ЦСУ СССР, "Таблицы смертности и средней продолжительности жизни населения СССР 1958-1959 гг." (М. 1962, стр. 4-6
     *               "Таблицы смертности и средней продолжительности жизни населения РСФСР 1958-1959 гг.", М. [1963], стр. 2-5
     *               "Таблицы смертности и ожидаемой продолжительности жизни населения", М. 1989, стр. 6
     * отличающейся от западной 
     *     https://www.ssa.gov/oact/HistEst/CohLifeTables/LifeTableDefinitions.pdf
     *     https://www.ssa.gov/oact/NOTES/pdf_studies/study120.pdf (page 4)
     * и проводящей линейную усредняющую интерполяцию по промежутку 24, а не 12 месяцев.    
     * Для возрастов 0-5 ЦСУ использует формулу для Lx опирающуюся на детальную статистику смертей, а не на их погодовую 
     * суммарную вероятность (стр. 5-6). Для возрастов 0-5 мы поэтому используем стандартную западную формулу. 
     */
    public static SingleMortalityTable from_qx(String path, double[] qx) throws Exception
    {
        SingleMortalityTable smt = new SingleMortalityTable();
        smt.source = path;
        smt.from_qx(qx);
        return smt;
    }

    private void from_qx(double[] qx) throws Exception
    {
        checkWritable();

        if (qx.length != MAX_AGE + 1)
            throw new IllegalArgumentException("Incorrect qx length");

        MortalityInfo prev_mi = null;

        /* we'll need the row for MAX_AGE+1 for Lx calculations */
        for (int age = 0; age <= MAX_AGE + 1; age++)
        {
            MortalityInfo mi = new MortalityInfo();
            mi.x = age;
            mi.qx = qx[Math.min(age, MAX_AGE)];
            mi.px = 1 - mi.qx;

            if (age == 0)
            {
                mi.lx = 100_000;
            }
            else
            {
                mi.lx = prev_mi.lx - prev_mi.dx;
                if (mi.lx < 0)
                    mi.lx = 0;
            }

            mi.dx = (int) Math.round(mi.lx * mi.qx);
            m.put(mi.x, mi);
            prev_mi = mi;
        }

        // calculate Lx
        for (int age = 0; age <= MAX_AGE; age++)
        {
            MortalityInfo mi = m.get(age);
            mi.Lx = mi.lx - mi.dx / 2;

            if (age >= 5)
            {
                // формула ЦСУ
                MortalityInfo prev = m.get(age - 1);
                MortalityInfo next = m.get(age + 1);
                mi.Lx += (next.dx - prev.dx) / 24;
            }

            if (mi.Lx < 0)
                mi.Lx = 0.0;
        }

        // calculate Tx and ex
        for (int age = 0; age <= MAX_AGE; age++)
        {
            MortalityInfo mi = m.get(age);
            for (int x = age; x <= MAX_AGE; x++)
            {
                if (mi.Tx == null)
                    mi.Tx = 0.0;
                mi.Tx += m.get(x).Lx;
            }

            if (mi.lx != 0)
            {
                mi.ex = mi.Tx / mi.lx;
            }
            else if (mi.Tx != 0)
            {
                throw new Exception("Internal error while building life table");
            }
            else
            {
                mi.ex = 0;
            }
        }

        /* delete auxiliary row */
        m.remove(MAX_AGE + 1);

        validate();
    }

    /*****************************************************************************************************/

    /*
     * Вычислить таблицу из массива lx.
     */
    public static SingleMortalityTable from_lx(String path, double[] lx) throws Exception
    {
        return from_qx(path, lx2qx(lx));
    }

    public static double[] lx2qx(double[] lx) throws Exception
    {
        if (lx.length != MAX_AGE + 1)
            throw new IllegalArgumentException("Incorrect lx length");

        if (Util.differ(lx[0], 100_000))
            throw new IllegalArgumentException("Invalid lx[0]");

        double[] qx = new double[lx.length];

        for (int age = 0; age <= lx.length; age++)
        {
            if (age < lx.length && lx[age] > 0)
            {
                double dx = lx[age] - lx[age + 1];
                qx[age] = dx / lx[age];
            }
            else
            {
                qx[age] = qx[age - 1] * (qx[age - 1] / qx[age - 2]);
            }
        }

        return qx;
    }

    /*****************************************************************************************************/

    public void saveTable(String filepath, String comment) throws Exception
    {
        final String nl = "\n";

        StringBuilder sb = new StringBuilder();
        if (comment != null && comment.length() != 0)
            sb.append("# " + comment + nl);

        sb.append("# Возраст в годах, Числа доживающих до возраста х лет, Числа умирающих при переходе от возраста x к возрасту х+1 лет, ");
        sb.append("Вероятность умереть в течение предстоящего года жизни, Вероятность дожить до возраста х+1 лет, Числа живущих в возрасте х лет, ");
        sb.append("Числа прожитых человеколет, Средняя продолжительность предстоящей жизни" + nl);
        sb.append("# x, lx, dx, qx, px, Lx, Tx, ex" + nl + nl);

        for (int age = 0; age <= MAX_AGE; age++)
        {
            MortalityInfo mi = m.get(age);
            sb.append(String.format("%-8d", mi.x));
            sb.append(String.format("%-8d", Math.round(mi.lx)));
            sb.append(String.format("%-8d", Math.round(mi.dx)));
            sb.append(String.format("%-8.5f", mi.qx));
            sb.append(String.format("%-8.5f", mi.px));

            if (mi.Lx != null)
                sb.append(String.format("%-8d", Math.round(mi.Lx)));
            else
                sb.append(String.format("%-8s", "ND"));

            if (mi.Tx != null)
                sb.append(String.format("%-8d", Math.round(mi.Tx)));
            else
                sb.append(String.format("%-8s", "ND"));

            sb.append(String.format("%.2f", mi.ex));
            sb.append(nl);
        }

        Util.writeAsFile(filepath, sb.toString());
    }

    /*****************************************************************************************************/

    public String dump()
    {
        final String nl = "\n";
        StringBuilder sb = new StringBuilder();

        try
        {
            sb.append(source + nl + nl);
            // sb.append("# x, lx, dx, qx, px, Lx, Tx, ex" + nl + nl);

            sb.append(" x        lx      dx      qx      px     Lx       Tx     ex" + nl);
            sb.append("===     ======  ======= ======= ======= =====  ======== =====" + nl);

            for (int age = 0; age <= MAX_AGE; age++)
            {
                MortalityInfo mi = m.get(age);
                sb.append(String.format("%-8d", mi.x));
                sb.append(String.format("%-8d", Math.round(mi.lx)));
                sb.append(String.format("%-8d", Math.round(mi.dx)));
                sb.append(String.format("%-8.5f", mi.qx));
                sb.append(String.format("%-8.5f", mi.px));

                if (mi.Lx != null)
                    sb.append(String.format("%-8d", Math.round(mi.Lx)));
                else
                    sb.append(String.format("%-8s", "ND"));

                if (mi.Tx != null)
                    sb.append(String.format("%-8d", Math.round(mi.Tx)));
                else
                    sb.append(String.format("%-8s", "ND"));

                sb.append(String.format("%.2f", mi.ex));
                sb.append(nl);
            }
        }
        catch (Exception ex)
        {
            sb.append(nl + nl + "Exception: " + ex.getLocalizedMessage());
        }

        return sb.toString();
    }

    /*****************************************************************************************************/

    private String source;
    private final String tid = FastUUID.getUniqueId();

    public int hashCode()
    {
        return tid.hashCode();
    }

    public boolean equals(Object x)
    {
        if (x == null || !(x instanceof SingleMortalityTable))
            return false;
        return ((SingleMortalityTable) x).tid.equals(tid);
    }

    public String source()
    {
        return source;
    }

    /*****************************************************************************************************/

    public void seal()
    {
        sealed = true;
    }

    private void checkWritable() throws Exception
    {
        if (sealed)
            throw new Exception("Table is sealed and cannot be modified");
    }

    public String toString()
    {
        // return source;
        return dump();
    }

    /*****************************************************************************************************/

    private Map<Integer, double[]> maxage2daily_lx = new HashMap<>();

    public void clear_daily_lx() throws Exception
    {
        maxage2daily_lx.clear();
    }

    public void attach_daily_lx(double[] dlx) throws Exception
    {
        maxage2daily_lx.clear();
        if (0 != (dlx.length % DAYS_PER_YEAR))
            throw new Exception("Invalid length");
        int maxage = (dlx.length / DAYS_PER_YEAR) - 1;
        if (maxage <= 0 || maxage > MAX_AGE)
            throw new Exception("Invalid length");
        maxage2daily_lx.put(maxage, dlx);
    }

    public boolean has_daily_lx() throws Exception
    {
        return has_daily_lx(MAX_AGE);
    }

    public boolean has_daily_lx(int maxage) throws Exception
    {
        return null != maxage2daily_lx.get(maxage);
    }

    /*
     * Построить кривую l(x) интерполированную по дням с длиной до возраста MAX_AGE включительно 
     */
    public double[] daily_lx() throws Exception
    {
        double[] daily_lx = maxage2daily_lx.get(MAX_AGE);

        if (daily_lx == null)
        {
            double[] yearly_lx = lx();

            /*
             * Провести дневную кривую так что
             *       daily_lx[0]         = yearly_lx[0]
             *       daily_lx[365]       = yearly_lx[1]
             *       daily_lx[365 * 2]   = yearly_lx[2]
             *       etc.
             */
            daily_lx = InterpolateYearlyToDailyAsValuePreservingMonotoneCurve.yearly2daily(yearly_lx);

            /*
             * Базовая проверка правильности
             */
            if (Util.differ(daily_lx[0], yearly_lx[0]) ||
                Util.differ(daily_lx[365 * 1], yearly_lx[1]) ||
                Util.differ(daily_lx[365 * 2], yearly_lx[2]) ||
                Util.differ(daily_lx[365 * 3], yearly_lx[3]) ||
                !Util.isNonNegative(daily_lx))
            {
                throw new Exception("Ошибка в построении daily_lx");
            }

            // может не спадать, если для какого-то года смертность (qx) нулевая, но это было бы невозможным
            Util.assertion(Util.isMonotonicallyDecreasingTowardsZero(daily_lx, true) || Util.isMonotonicallyDecreasingTowardsOne(daily_lx, true));

            maxage2daily_lx.put(MAX_AGE, daily_lx);
        }

        return daily_lx;
    }

    /*
     * Построить кривую l(x) интерполированную по дням с длиной до возраста maxage включительно 
     */
    public double[] daily_lx(int maxage) throws Exception
    {
        if (maxage == MAX_AGE)
            return daily_lx();

        double[] daily_lx = maxage2daily_lx.get(maxage);
        if (daily_lx != null)
            return daily_lx;

        daily_lx = maxage2daily_lx.get(MAX_AGE);
        if (daily_lx != null)
        {
            daily_lx = Util.splice(daily_lx, 0, DAYS_PER_YEAR * (maxage + 1) - 1);
            maxage2daily_lx.put(maxage, daily_lx);
            return daily_lx;
        }

        /*
         * Провести дневную кривую так что
         *       daily_lx[0]         = yearly_lx[0]
         *       daily_lx[365]       = yearly_lx[1]
         *       daily_lx[365 * 2]   = yearly_lx[2]
         *       etc.
         */
        double[] yearly_lx = Util.splice(lx(), 0, maxage);
        daily_lx = InterpolateYearlyToDailyAsValuePreservingMonotoneCurve.yearly2daily(yearly_lx);

        /*
         * Базовая проверка правильности
         */
        if (Util.differ(daily_lx[0], yearly_lx[0]) ||
            Util.differ(daily_lx[365 * 1], yearly_lx[1]) ||
            Util.differ(daily_lx[365 * 2], yearly_lx[2]) ||
            Util.differ(daily_lx[365 * 3], yearly_lx[3]))
        {
            throw new Exception("Ошибка в построении daily_lx");
        }

        // может не спадать, если для какого-то года смертность (qx) нулевая, но это было бы невозможным
        Util.assertion(Util.isMonotonicallyDecreasing(daily_lx, true));

        maxage2daily_lx.put(maxage, daily_lx);
        return daily_lx;
    }
}
