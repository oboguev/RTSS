package rtss.eval;

import java.util.HashMap;
import java.util.Map;

import rtss.data.mortality.CombinedMortalityTable;
import rtss.data.mortality.synthetic.MortalityTableADH;
import rtss.data.population.projection.ForwardPopulationT;
import rtss.data.population.struct.Population;
import rtss.data.population.struct.PopulationContext;
import rtss.data.population.synthetic.PopulationADH;
import rtss.data.rates.Recalibrate;
import rtss.data.rates.Recalibrate.Rates;
import rtss.data.selectors.Area;
import rtss.data.selectors.Gender;
import rtss.data.selectors.Locality;
import rtss.util.Util;

/*
 * Вычислить число смертей в указанном году,
 * и долю детских смертей среди них.
 */
public class DeathsForYear
{
    public static void main(String[] args)
    {
        try
        {
            // АДХ-РСФСР стр. 164
            final int year = 1939;
            final double cbr = 39.8;
            final double cdr = 23.9;
            final int uptoAge = 5;
            new DeathsForYear().eval(Area.RSFSR, year, cbr, cdr, uptoAge);
            new DeathsForYear().eval(Area.RSFSR, year, cbr, cdr, 17);
            new DeathsForYear().eval(Area.RSFSR, year, cbr, cdr, 2);

            new DeathsForYear().main_rsfsr_1();
            new DeathsForYear().main_ussr(false);
            new DeathsForYear().main_ussr(true);

            Util.out("*** Completed");
        }
        catch (Throwable ex)
        {
            ex.printStackTrace();
        }
    }

    private void eval(Area area, int year, double cbr, double cdr, int uptoAge) throws Exception
    {
        CombinedMortalityTable mt = MortalityTableADH.getMortalityTable(area, year);
        Population p = PopulationADH.getPopulation(area, year);
        cbr = Recalibrate.m2e(area, year, cbr);

        ForwardPopulationT fw = new ForwardPopulationT();
        fw.setBirthRateTotal(cbr);
        fw.forward(p.toPopulationContext(), mt, 1.0);

        PopulationContext dx = fw.deathsByGenderAge();
        double d_all = dx.sum();
        double d_children = dx.sumAges(Locality.TOTAL, Gender.BOTH, 0, uptoAge);

        Util.out(String.format("В %d году в %s умерли %s человек", year, area.toString(), f2s(d_all)));
        Util.out(String.format("Из них дети в возрастах 0-%d лет: %s", uptoAge, f2s(d_children)));
        Util.out(String.format("Или %.1f%%", d_children / d_all * 100));
        Util.noop();
        Util.out("");
    }

    private String f2s(double v)
    {
        String s = String.format("%,15.0f", v);
        while (s.startsWith(" "))
            s = s.substring(1);
        return s;
    }

    /* ========================================================== */

    private void main_ussr(boolean high) throws Exception
    {
        Util.out("");
        Util.out("================================================================");
        Util.out("");
        Util.out("Вычисление смертей по структуре населения СССР, рождаемости СССР и возрастной смертности РСФСР");
        Util.out("");
        if (high)
            Util.out("Вариант высокой смертности АДХ");
        else
            Util.out("Основной вариант АДХ");
        Util.out("Для 1939 года показаны варианты до и после расширения территории");
        Util.out("");
        Util.out("год все_смерти смерти_0-2 смерти_0-4 %смертей_0-2 %смертей_0-4 %смертей_3-100 %смертей_5-100");
        Util.out("");

        for (int year = 1927; year <= 1940; year++)
        {
            if (year == 1939)
            {
                main_ussr(year, high, "-границы-1938");
                main_ussr(year, high, "-границы-1946");
            }
            else
            {
                main_ussr(year, high, "");
            }
        }
    }

    /* ================================================================================ */

    private void main_rsfsr_1() throws Exception
    {
        Util.out("");
        Util.out("================================================================");
        Util.out("");
        Util.out("Доля (%) смертей в возрастах 1–2 среди смертей в возрастах 1–4");
        Util.out("");

        // Доля смертей в возрастах 1–2 среди смертей в возрастах 1–4
        for (int year = 1927; year <= 1940; year++)
        {
            CombinedMortalityTable mt = MortalityTableADH.getMortalityTable(Area.RSFSR, year);
            Population p = PopulationADH.getPopulation(Area.RSFSR, year);
            Rates rates = rsfsrRates(year);
            rates = Recalibrate.m2e(rates);

            ForwardPopulationT fw = new ForwardPopulationT();
            fw.setBirthRateTotal(rates.cbr);
            fw.forward(p.toPopulationContext(), mt, 1.0);

            PopulationContext dx = fw.deathsByGenderAge();
            double d_14 = dx.sumAges(Locality.TOTAL, Gender.BOTH, 1, 4);
            double d_12 = dx.sumAges(Locality.TOTAL, Gender.BOTH, 1, 2);
            double pct = 100 * d_12 / d_14;
            Util.out(String.format("%d %.1f", year, pct));
        }
    }

    private Map<Integer, Rates> mRSFSR = new HashMap<>();

    private Rates rsfsrRates(int year) throws Exception
    {
        initRsfsrRates();
        Rates r = mRSFSR.get(year);
        return r;
    }

    void initRsfsrRates()
    {
        // АДХ-РСФСР стр. 164
        mRSFSR.put(1927, new Rates(49.6, 28.6));
        mRSFSR.put(1928, new Rates(48.9, 26.8));
        mRSFSR.put(1929, new Rates(47.0, 28.6));
        mRSFSR.put(1930, new Rates(43.9, 27.3));
        mRSFSR.put(1931, new Rates(43.3, 30.3));
        mRSFSR.put(1932, new Rates(39.3, 29.8));
        mRSFSR.put(1933, new Rates(32.3, 51.0));
        mRSFSR.put(1934, new Rates(28.7, 26.1));
        mRSFSR.put(1935, new Rates(34.8, 23.6));
        mRSFSR.put(1936, new Rates(37.5, 26.2));
        mRSFSR.put(1937, new Rates(41.5, 26.2));
        mRSFSR.put(1938, new Rates(40.9, 25.6));
        mRSFSR.put(1939, new Rates(39.8, 23.9));
        mRSFSR.put(1940, new Rates(34.6, 23.2));
    }

    /* ================================================================================ */

    private void main_ussr(int year, boolean high, String suffix) throws Exception
    {
        CombinedMortalityTable mt = MortalityTableADH.getMortalityTable(Area.RSFSR, year);
        Population p = PopulationADH.getPopulation(Area.USSR, year + suffix);
        Rates rates = ussrRates(year, high);
        rates = Recalibrate.m2e(rates);

        ForwardPopulationT fw = new ForwardPopulationT();
        fw.setBirthRateTotal(rates.cbr);
        fw.forward(p.toPopulationContext(), mt, 1.0);

        PopulationContext dx = fw.deathsByGenderAge();
        double d_all = dx.sum();
        double d_02 = dx.sumAges(Locality.TOTAL, Gender.BOTH, 0, 2);
        double d_04 = dx.sumAges(Locality.TOTAL, Gender.BOTH, 0, 4);
        double pct_02 = 100 * d_02 / d_all;
        double pct_04 = 100 * d_04 / d_all;
        double pct_3_100 = 100 - pct_02;
        double pct_5_100 = 100 - pct_04;

        Util.out(String.format("%d %,d %,d %,d %.1f %.1f %.1f %.1f", year,
                               Math.round(d_all), Math.round(d_02), Math.round(d_04),
                               pct_02, pct_04, pct_3_100, pct_5_100));
    }

    private Map<Integer, Rates> mUssrMain = new HashMap<>();
    private Map<Integer, Rates> mUssrHigh = new HashMap<>();

    private Rates ussrRates(int year, boolean high) throws Exception
    {
        initUssrRates();
        Rates r = mUssrMain.get(year);
        if (high && mUssrHigh.containsKey(year))
            r = mUssrHigh.get(year);
        return r;
    }

    private void initUssrRates() throws Exception
    {
        // АДХ-СССР стр. 120-121
        mUssrMain.put(1927, new Rates(46.3, 26.5));
        mUssrMain.put(1928, new Rates(45.3, 25.3));
        mUssrMain.put(1929, new Rates(44.1, 26.5));
        mUssrMain.put(1930, new Rates(42.2, 27.0));
        mUssrMain.put(1931, new Rates(40.5, 28.0));
        mUssrMain.put(1932, new Rates(35.9, 29.5));
        mUssrMain.put(1933, new Rates(34.7, 71.6));
        mUssrMain.put(1934, new Rates(30.4, 21.7));
        mUssrMain.put(1935, new Rates(33.0, 20.6));
        mUssrMain.put(1936, new Rates(34.6, 20.0));
        mUssrMain.put(1937, new Rates(39.9, 21.7));
        mUssrMain.put(1938, new Rates(39.0, 20.9));
        mUssrMain.put(1939, new Rates(40.0, 20.1));
        mUssrMain.put(1940, new Rates(36.1, 21.7));

        mUssrHigh.put(1937, new Rates(40.0, 23.4));
        mUssrHigh.put(1938, new Rates(39.1, 22.7));
        mUssrHigh.put(1939, new Rates(40.2, 20.1));
        mUssrHigh.put(1940, new Rates(36.2, 21.7));
    }
}
