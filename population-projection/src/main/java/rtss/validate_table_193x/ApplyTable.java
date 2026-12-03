package rtss.validate_table_193x;

import static rtss.data.population.projection.ForwardPopulation.years2days;

import java.util.ArrayList;
import java.util.List;

import rtss.data.ValueConstraint;
import rtss.data.mortality.CombinedMortalityTable;
import rtss.data.mortality.synthetic.MatchMortalityTable;
import rtss.data.mortality.synthetic.PatchMortalityTable;
import rtss.data.mortality.synthetic.PatchMortalityTable.PatchInstruction;
import rtss.data.mortality.synthetic.PatchMortalityTable.PatchOpcode;
import rtss.data.population.projection.ForwardPopulationT;
import rtss.data.population.projection.ForwardPopulationUR;
import rtss.data.population.struct.Population;
import rtss.data.population.struct.PopulationByLocality;
import rtss.data.population.struct.PopulationContext;
import rtss.data.population.synthetic.PopulationADH;
import rtss.data.rates.Recalibrate;
import rtss.data.rates.Recalibrate.Rates;
import rtss.data.selectors.Area;
import rtss.data.selectors.Gender;
import rtss.data.selectors.Locality;
import rtss.forward_1926_193x.Adjust_1937;
import rtss.forward_1926_193x.Adjust_1939;
import rtss.util.Util;
import rtss.util.plot.ChartXYSPlineBasic;
import rtss.util.plot.PopulationChart;

/*
 * Приложить таблицу смертности ГКС 1938-1939 для передвижки населения переписи 1937 года 
 * к моменту переписи 1939 года. Сравнить результаты. 
 */
public class ApplyTable
{
    public static void main(String[] args)
    {
        try
        {
            new ApplyTable().do_main("mortality_tables/USSR/1938-1939");
        }
        catch (Throwable ex)
        {
            Util.err("** Exception");
            ex.printStackTrace();
        }
    }

    private ApplyTable() throws Exception
    {
    }

    final boolean DoSmoothPopulation = true;

    private static final int FloorAgeBase = 0;
    private static final int FloorAgeLow = 3;
    private static final int FloorAgeHigh = 20;

    private static final boolean ShowPopulationSliceComparison = true;
    private static final boolean ShowDivergence = false;
    private static final boolean ShowMatchedTable = true;

    private void do_main(String tablePath) throws Exception
    {
        final PopulationByLocality p1937_original = PopulationByLocality.census(Area.USSR, 1937).smooth(DoSmoothPopulation);
        // final PopulationContext p1937 = p1937_original.toPopulationContext();
        final PopulationContext p1937 = new Adjust_1937().adjust(p1937_original).toPopulationContext();

        final PopulationByLocality p1939_original = PopulationByLocality.census(Area.USSR, 1939).smooth(DoSmoothPopulation);
        final PopulationContext p1939 = new Adjust_1939().adjust(Area.USSR, p1939_original).toPopulationContext();

        /*
         * Сдвинуть структуру населения по переписи 1939 года вниз по возрасту 
         * на размер промежутка между периписями 
         */
        PopulationContext p1939_down = move_down_1939(p1939.toTotal());
        if (ShowPopulationSliceComparison)
        {
            PopulationChart.chart("Сравнение возрастных слоёв по переписям 1937 и 1939 гг.")
                    .show("1937", p1937.toTotal())
                    .show("1939", p1939_down)
                    .display();
        }

        // print_difference(p1939_down, p1937.toTotal());

        CombinedMortalityTable mt = new CombinedMortalityTable(tablePath);

        printExpectedDeaths(p1937, p1939, mt);
        printActualDeaths(p1937, p1939_down);

        evalRequiredAmplification(p1937, p1939, mt);

        for_adh_population(mt);

        Util.out("*** Complete");

        Util.noop();
    }

    /* ============================================================================================================================== */

    /*
     * Определить требуемое увеличение коэффиентов смертности ЦУНХУ для совпадения наличного населения по переписи 1937 гола
     * с его остатоком по переписи 1939 года. Определяется для трёх полов (муж, жен, оба) и возрастных групп от 3-100 до 20-100.
     */
    private void evalRequiredAmplification(final PopulationContext p1937, final PopulationContext p1939, final CombinedMortalityTable mt)
            throws Exception
    {
        Util.out("");
        Util.out("===============================================================================");
        Util.out("");

        for (Gender gender : Gender.ThreeGenders)
        {
            Util.out("Множитель коэффциентов смертности для схождения численности населения (в возрастах 3-100 лет) январь 1937 -> январь 1939 по передвижке");
            Util.out("к численности по переписи января 1939 года для пола " + gender.name() + ":");
            Util.out("возраст в 1939 --- для раздельной передвижки городского и сельского населения --- для передвижки без разбивки населения по типу местности");

            Double final_multiplier_t = null;

            for (int floorAge = FloorAgeLow; floorAge <= FloorAgeHigh; floorAge++)
            {
                double multiplier_t = find_multiplier(p1937.toTotal(), p1939.toTotal(), mt, false, floorAge, gender);
                double multiplier_ur = find_multiplier(p1937, p1939, mt, true, floorAge, gender);
                Util.out(String.format("%-2d %.4f %.4f", floorAge, multiplier_ur, multiplier_t));

                if (Util.False)
                {
                    double diff_t = difference(p1937.toTotal(), p1939.toTotal(), mt, multiplier_t, false, 3, gender);
                    double diff_ur = difference(p1937, p1939, mt, multiplier_ur, true, 3, gender);
                    Util.unused(diff_t, diff_ur);
                }

                if (final_multiplier_t == null)
                    final_multiplier_t = multiplier_t;
            }

            if (ShowDivergence)
            {
                Util.out("");
                Util.out(String.format("При множителе %.4f", final_multiplier_t));
                show_divergence(p1937, p1939, mt, final_multiplier_t, gender);

                Util.out("");
                Util.out(String.format("При множителе %.4f", 1.4));
                show_divergence(p1937, p1939, mt, 1.4, gender);
            }

            Util.out("");
            Util.out("=============================================================");
            Util.out("");
        }
    }

    private void show_divergence(PopulationContext p1937, PopulationContext p1939, CombinedMortalityTable mt, double multiplier, Gender gender)
            throws Exception
    {
        PopulationContext p = forward_without_births(p1937.toTotal(), p1939.toTotal(), mt, multiplier, false, gender);
        p = p.selectByAgeYears(3, Population.MAX_AGE);
        p = p.sub(p1939.toTotal().selectByAgeYears(3, Population.MAX_AGE), ValueConstraint.NONE);

        p.display("Расхождение между переписью 1939 года и передвижкой с множителем " + multiplier);
    }

    /* ================================================================================================================== */

    private double find_multiplier(
            final PopulationContext p1937,
            final PopulationContext p1939,
            CombinedMortalityTable mt,
            boolean ur,
            int floorAge,
            Gender gender) throws Exception
    {
        double mmax = 1.9;
        int mmaxcount = 0;

        double m1 = 0.5;
        double m2 = mmax;

        for (int pass = 0;; pass++)
        {
            if (pass > 10000)
                throw new Exception("вычисление не сходится");

            double m = (m1 + m2) / 2;

            if (Util.False && Math.abs(m1 - m2) < 0.0005)
                return m;

            double d = difference(p1937, p1939, mt, m, ur, floorAge, gender);
            if (Math.abs(d) < 100)
                return m;

            if (Math.abs(m1 - m2) < 0.00005 && Math.abs(d) > 40_000)
                return -1;

            if (Math.abs(m1 - m2) < 0.00005 && Math.abs(d) < 20_000)
                return m;

            if (Math.abs(m - mmax) < 0.001)
            {
                if (mmaxcount++ >= 5 && Util.False)
                {
                    mmaxcount = 0;
                    mmax += 0.1;
                    m2 += 0.1;
                }
            }

            if (d > 0)
            {
                // передвижка даёт слишком много населения, повысить мультипликатор смертности
                m1 = m;
            }
            else
            {
                // передвижка даёт слишком мало населения, понизить мультипликатор смертности
                m2 = m;
            }
        }
    }

    private double difference(
            final PopulationContext p1937,
            final PopulationContext p1939,
            CombinedMortalityTable mt,
            double multiplier,
            boolean ur,
            int floorAge,
            Gender gender) throws Exception
    {
        PatchInstruction instruction = new PatchInstruction(PatchOpcode.Multiply, 0, Population.MAX_AGE, multiplier);
        CombinedMortalityTable xmt = PatchMortalityTable.patch(mt, instruction, "с множителем " + multiplier);
        PopulationContext p = forward_without_births(p1937, p1939, xmt, ur, null);
        return difference(p, p1939, floorAge, gender);
    }

    private double difference(final PopulationContext p, final PopulationContext p1939, int floorAge, Gender gender) throws Exception
    {
        double v_p = p.sumAges(Locality.TOTAL, gender, floorAge, Population.MAX_AGE);
        double v_p1939 = p1939.sumAges(Locality.TOTAL, gender, floorAge, Population.MAX_AGE);
        return v_p - v_p1939;
    }

    /* ================================================================================================================== */

    private PopulationContext forward_without_births(
            final PopulationContext p1937,
            final PopulationContext p1939,
            final CombinedMortalityTable mt,
            double multiplier,
            final boolean ur,
            Gender printDeathsForGender) throws Exception
    {
        PatchInstruction instruction = new PatchInstruction(PatchOpcode.Multiply, 0, Population.MAX_AGE, multiplier);
        CombinedMortalityTable xmt = PatchMortalityTable.patch(mt, instruction, "с множителем " + multiplier);
        return forward_without_births(p1937, p1939, xmt, ur, printDeathsForGender);
    }

    private PopulationContext forward_without_births(
            final PopulationContext p1937,
            final PopulationContext p1939,
            final CombinedMortalityTable mt,
            final boolean ur,
            Gender printDeathsForGender) throws Exception
    {
        if (ur)
            return forward_without_births_ur(p1937, p1939, mt, printDeathsForGender);
        else
            return forward_without_births_t(p1937, p1939, mt, printDeathsForGender);
    }

    private PopulationContext forward_without_births_ur(
            final PopulationContext p1937,
            final PopulationContext p1939,
            final CombinedMortalityTable mt,
            Gender printDeathsForGender) throws Exception
    {
        double urban_male_fraction_1937 = urban_fraction(p1937, Gender.MALE);
        double urban_male_fraction_1939 = urban_fraction(p1939, Gender.MALE);
        double urban_male_fraction_1938 = (urban_male_fraction_1937 + urban_male_fraction_1939) / 2;

        double urban_female_fraction_1937 = urban_fraction(p1937, Gender.FEMALE);
        double urban_female_fraction_1939 = urban_fraction(p1939, Gender.FEMALE);
        double urban_female_fraction_1938 = (urban_female_fraction_1937 + urban_female_fraction_1939) / 2;

        PopulationContext p = p1937.clone();

        /* 1937 -> 1938 */
        ForwardPopulationUR fw = new ForwardPopulationUR();
        fw.setBirthRateUrban(0);
        fw.setBirthRateRural(0);
        fw.forward(p, mt, 1.0);

        /*
         * Перераспределить население между городским и сельским, отражая урбанизацию 
         */
        urbanize(p, Gender.MALE, urban_male_fraction_1938);
        urbanize(p, Gender.FEMALE, urban_female_fraction_1938);

        /* 1938 -> 1939 */
        fw = new ForwardPopulationUR();
        fw.setBirthRateUrban(0);
        fw.setBirthRateRural(0);
        fw.forward(p, mt, 1.0);

        /* последний отрезок в 11 дней */
        fw = new ForwardPopulationUR();
        fw.setBirthRateUrban(0);
        fw.setBirthRateRural(0);
        fw.forward(p, mt, 0.03);

        return p;
    }

    private PopulationContext forward_without_births_t(
            final PopulationContext p1937,
            final PopulationContext p1939,
            final CombinedMortalityTable mt,
            Gender printDeathsForGender) throws Exception
    {
        PopulationContext p = p1937.clone();

        double allDeaths = 0;
        double genderDeaths = 0;

        /* 1937 -> 1938 */
        ForwardPopulationT fw = new ForwardPopulationT();
        fw.setBirthRateTotal(0);
        fw.forward(p, mt, 1.0);
        allDeaths += fw.getObservedDeaths();
        if (printDeathsForGender != null)
            genderDeaths += fw.deathsByGenderAge().sum(printDeathsForGender, 0, Population.MAX_AGE);

        /* 1938 -> 1939 */
        fw = new ForwardPopulationT();
        fw.setBirthRateTotal(0);
        fw.forward(p, mt, 1.0);
        allDeaths += fw.getObservedDeaths();
        if (printDeathsForGender != null)
            genderDeaths += fw.deathsByGenderAge().sum(printDeathsForGender, 0, Population.MAX_AGE);

        /* последний отрезок в 11 дней */
        fw = new ForwardPopulationT();
        fw.setBirthRateTotal(0);
        fw.forward(p, mt, 0.03);
        allDeaths += fw.getObservedDeaths();
        if (printDeathsForGender != null)
            genderDeaths += fw.deathsByGenderAge().sum(printDeathsForGender, 0, Population.MAX_AGE);

        if (printDeathsForGender != null)
        {
            Util.out(String
                    .format("Общее число смертей во всех возрастах и обеих полах в наличном на момент переписи 1937 года населении (без новых рождений) к 1939 году: %,d тыс. чел.",
                            (int) Math.round(allDeaths / 1000)));

            Util.out(String
                    .format("Общее число смертей пола %s во всех возрастах в наличном на момент переписи 1937 года населении (без новых рождений) к 1939 году: %,d тыс. чел.",
                            printDeathsForGender.name(),
                            (int) Math.round(genderDeaths / 1000)));
        }

        Util.unused(genderDeaths);

        return p;
    }

    /* ================================================================================================================== */

    public double urban_fraction(final PopulationContext p, final Gender gender) throws Exception
    {
        double urban = p.sumDays(Locality.URBAN, gender, 0, p.MAX_DAY);
        double total = p.sumDays(Locality.TOTAL, gender, 0, p.MAX_DAY);
        return urban / total;
    }

    /*
     * Перенести часть населения из сельского в городское для достижения указанного уровня урбанизации.
     * Мы вычисляем требуемое количество передвижения и переносим это население.
     * Перенос прилагается только к возрастным группам 0-49, сельские группы в возрасте 50+ остаются неизменными.
     * В группах 0-49 перенос распределяется равномерно, пропорционально численности этих групп.  
     */
    public void urbanize(
            PopulationContext p,
            final Gender gender,
            final double target_urban_level)
            throws Exception
    {
        /*
         * Целевая и текущая численность городского населения во всех возрастах
         */
        double total_population = p.sumAllAges(Locality.TOTAL, gender);
        double target_urban = target_urban_level * total_population;
        double current_urban = p.sumAllAges(Locality.URBAN, gender);

        /*
         * Численность населения, которое нужно перенести 
         */
        double move = target_urban - current_urban;
        if (move < 0)
            throw new Exception("Negative rural -> urban movement amount");

        /*
         * Мы переносим население из сельского в городское в возрастных группах 0-49.
         * Группы 50+ остаются неизменными.
         * Переносимое население распределяется равномерно между возрастами 0-49 
         * пропорционально их численности в сельском населении.
         */
        double rural049 = p.sumAllAges(Locality.RURAL, gender);

        double factor = move / rural049;

        for (int age = 0; age <= 49; age++)
        {
            for (int nd = p.firstDayForAge(age); nd <= p.lastDayForAge(age); nd++)
            {
                double r2 = p.getDay(Locality.RURAL, gender, nd);
                move = r2 * factor;
                p.subDay(Locality.RURAL, gender, nd, move);
                p.addDay(Locality.URBAN, gender, nd, move);
            }
        }

        /*
         * Verify that new level (of transformed population) is correct
         */
        if (Util.differ(target_urban_level, urban_fraction(p, gender), 0.4 * 0.01))
            throw new Exception("Miscalculated urbanization");
    }

    /* ================================================================================================================== */

    /*
     * Сдвинуть структуру населения по переписи 1939 года вниз по возрасту 
     * на размер промежутка между периписями 1937 и 1939 гг. 
     */
    private PopulationContext move_down_1939(final PopulationContext p1939) throws Exception
    {
        PopulationContext p1939_down = p1939.moveDownByDays(2 * 365 + 11);
        fill_upper_ages(p1939_down, p1939, Gender.MALE);
        fill_upper_ages(p1939_down, p1939, Gender.FEMALE);
        return p1939_down;
    }

    private void fill_upper_ages(PopulationContext p1939_down, final PopulationContext p1939, Gender gender) throws Exception
    {
        double v97 = p1939.sumAge(Locality.TOTAL, gender, 97);
        double v98 = p1939.sumAge(Locality.TOTAL, gender, 98);
        double v99 = p1939.sumAge(Locality.TOTAL, gender, 99);
        double v100 = p1939.sumAge(Locality.TOTAL, gender, 100);

        double f98 = within_range(v98 / v97, 0.3, 0.9, 0.7);
        double f99 = within_range(v99 / v97, 0.3, 0.9, 0.6);
        double f100 = within_range(v100 / v97, 0.3, 0.9, 0.5);

        fill_upper_ages(p1939_down, gender, 97, 98, f98);
        fill_upper_ages(p1939_down, gender, 97, 99, f99);
        fill_upper_ages(p1939_down, gender, 97, 100, f100);
    }

    private void fill_upper_ages(PopulationContext p1939_down, Gender gender, int year_age_from, int year_age_to, double f) throws Exception
    {
        int from_nd1 = years2days(year_age_from);
        int from_nd2 = from_nd1 + 365 - 1;
        int to_nd1 = years2days(year_age_to);

        for (int nd = from_nd1; nd <= from_nd2; nd++)
        {
            double v = p1939_down.getDay(Locality.TOTAL, gender, nd);
            p1939_down.setDay(Locality.TOTAL, gender, to_nd1 + (nd - from_nd1), v * f);
        }
    }

    private double within_range(double f, double fmin, double fmax, double fallback)
    {
        if (f > fmin && f < fmax)
            return f;
        else
            return fallback;
    }

    /* ====================================================================================================== */

    @SuppressWarnings("unused")
    private void print_difference(PopulationContext p1939_down, PopulationContext p1937) throws Exception
    {
        for (Gender gender : Gender.TwoGenders)
        {
            Util.out("");
            Util.out("Нехватка в переписи 1937 года для пола " + gender);
            for (int age = 16; age <= 32; age++)
            {
                double v39 = p1939_down.getYearValue(gender, age);
                double v37 = p1937.getYearValue(gender, age);
                double v = Math.max(0, v39 - v37);
                Util.out(String.format("%d %,d", age, (int) Math.ceil(v)));
            }
        }
    }

    /* ============================================================================================================================== */

    /*
     * На сколько требуется увеличить коэффициенты смертности таблицы ЦУНХУ, чтобы сумма смертей совпала с реконструкцией АДХ?
     */

    private void for_adh_population(CombinedMortalityTable mt) throws Exception
    {
        Util.out("");
        Util.out("На сколько требуется увеличить коэффициенты смертности таблицы в возрастах 5-100, чтобы сумма смертей совпала с реконструкцией АДХ?");

        /* значения по АДХ-СССР стр. 120, 135 */
        for_adh_population(mt, 1934, 30.4, 21.7, 204);
        for_adh_population(mt, 1935, 33.0, 20.6, 198);
        for_adh_population(mt, 1936, 34.6, 20.0, 186);

        for_adh_population(mt, 1937, 39.9, 21.7, 184);
        for_adh_population(mt, 1938, 39.0, 20.9, 174);
        for_adh_population(mt, 1939, 40.0, 20.1, 168);
        for_adh_population(mt, 1940, 36.1, 21.7, 184);
    }

    final private static double PROMILLE = 1000;

    private void for_adh_population(CombinedMortalityTable mt, int year, double cbr_middle, double cdr_middle, double imr) throws Exception
    {
        imr /= PROMILLE;

        PopulationByLocality p = null;
        if (year == 1939)
            p = PopulationADH.getPopulationByLocality(Area.USSR, "1939-in-borders-of-1938");
        else
            p = PopulationADH.getPopulationByLocality(Area.USSR, year);

        Rates r = Recalibrate.m2e(new Rates(cbr_middle, cdr_middle));
        double cbr = r.cbr;
        double cdr = r.cdr;

        double[] qx = mt.getSingleTable(Locality.TOTAL, Gender.BOTH).qx();

        List<PatchInstruction> instructions = new ArrayList<>();
        PatchInstruction instruction;

        /*
         * Младенческая смертность по АДХ
         */
        instruction = new PatchInstruction(PatchOpcode.Multiply, 0, 0, imr / qx[0]);
        instructions.add(instruction);

        instruction = new PatchInstruction(PatchOpcode.MultiplyWithDecay, 1, 5, imr / qx[0], 1.0);
        instructions.add(instruction);

        /*
         * Рабочий дескриптор для MatchMortalityTable.match.
         * Равномерно повысить коэффициенты смертности в возрастах 5-100 так, чтобы в населении @p 
         * при рождаемости @cbr достигалась смертность @cdr.
         */
        instruction = new PatchInstruction(PatchOpcode.Multiply, 5, Population.MAX_AGE, 1.0);
        instructions.add(instruction);

        MatchMortalityTable.match(mt, p, instructions, cbr, cdr, "модиф");
        Util.out(String.format("Для %d года все коэффициенты в возрастах 5-100 увеличены на %.4f", year, instruction.scale));

        if (ShowMatchedTable)
        {
            String xtitle = String.format("%d коэф. %.2f", year, instruction.scale);
            CombinedMortalityTable xmt = PatchMortalityTable.patch(mt, instructions, xtitle);
            display(xmt, xtitle);
        }
    }

    /* ============================================================================================================================== */

    /*
     * Вычислить ожидаемое по таблице ЦУНХУ количество смертей в наличном населении 1937-го года к переписи 1939 года 
     * для каждого пола и возрастов от 3-100 до 20-100 (возраст в 1937) 
     */
    private void printExpectedDeaths(PopulationContext p1937, PopulationContext p1939, CombinedMortalityTable mt) throws Exception
    {
        Util.out("===============================================================================");
        Util.out("");
        Util.out("Ожидаемое число смертей в наличном населении 1937-го года к переписи 1939 года");
        Util.out("для каждого пола и возрастов от 0-100 до 20-100 (возраст в 1937)");
        Util.out("");

        Util.out("Вариант передвижки Total (Urban + Rural вместе)");
        Util.out("");
        printExpectedDeaths(p1937, p1939, mt, false);

        Util.out("");
        Util.out("Вариант передвижки Urban/Rural по раздельности");
        Util.out("");
        printExpectedDeaths(p1937, p1939, mt, true);
    }

    private void printExpectedDeaths(PopulationContext p1937, PopulationContext p1939, CombinedMortalityTable mt, boolean ur) throws Exception
    {
        for (Gender gender : Gender.ThreeGenders)
        {
            for (int floorAge = FloorAgeBase; floorAge <= FloorAgeHigh; floorAge++)
            {
                if (ur)
                    printExpectedDeathsUR(p1937, p1939, mt, gender, floorAge);
                else
                    printExpectedDeathsT(p1937, mt, gender, floorAge);
            }
        }
    }

    private void printExpectedDeathsUR(PopulationContext p1937, PopulationContext p1939, CombinedMortalityTable mt, Gender gender, int floorAge)
            throws Exception
    {
        double deaths = 0;

        double urban_male_fraction_1937 = urban_fraction(p1937, Gender.MALE);
        double urban_male_fraction_1939 = urban_fraction(p1939, Gender.MALE);
        double urban_male_fraction_1938 = (urban_male_fraction_1937 + urban_male_fraction_1939) / 2;

        double urban_female_fraction_1937 = urban_fraction(p1937, Gender.FEMALE);
        double urban_female_fraction_1939 = urban_fraction(p1939, Gender.FEMALE);
        double urban_female_fraction_1938 = (urban_female_fraction_1937 + urban_female_fraction_1939) / 2;

        PopulationContext p = p1937.clone();

        /* 1937 -> 1938 */
        ForwardPopulationUR fw = new ForwardPopulationUR();
        fw.setBirthRateUrban(0);
        fw.setBirthRateRural(0);
        fw.forward(p, mt, 1.0);
        fw.validateDeathsByGenderAge();
        deaths += fw.deathsByGenderAge().sumAges(Locality.TOTAL, gender, floorAge, Population.MAX_AGE);

        /*
         * Перераспределить население между городским и сельским, отражая урбанизацию 
         */
        urbanize(p, Gender.MALE, urban_male_fraction_1938);
        urbanize(p, Gender.FEMALE, urban_female_fraction_1938);

        /* 1938 -> 1939 */
        fw = new ForwardPopulationUR();
        fw.setBirthRateUrban(0);
        fw.setBirthRateRural(0);
        fw.forward(p, mt, 1.0);
        fw.validateDeathsByGenderAge();
        deaths += fw.deathsByGenderAge().sumAges(Locality.TOTAL, gender, floorAge + 1, Population.MAX_AGE);

        /* последний отрезок в 11 дней */
        fw = new ForwardPopulationUR();
        fw.setBirthRateUrban(0);
        fw.setBirthRateRural(0);
        fw.forward(p, mt, 0.03);
        fw.validateDeathsByGenderAge();
        deaths += fw.deathsByGenderAge().sumAges(Locality.TOTAL, gender, floorAge + 2, Population.MAX_AGE);

        Util.out(String.format("%s %d %.1f", gender.name(), floorAge, deaths / 1000));
    }

    private void printExpectedDeathsT(PopulationContext p1937, CombinedMortalityTable mt, Gender gender, int floorAge) throws Exception
    {
        PopulationContext p = p1937.toTotal();

        double deaths = 0;

        /* 1937 -> 1938 */
        ForwardPopulationT fw = new ForwardPopulationT();
        fw.setBirthRateTotal(0);
        fw.forward(p, mt, 1.0);
        deaths += fw.deathsByGenderAge().sumAges(Locality.TOTAL, gender, floorAge, Population.MAX_AGE);

        /* 1938 -> 1939 */
        fw = new ForwardPopulationT();
        fw.setBirthRateTotal(0);
        fw.forward(p, mt, 1.0);
        deaths += fw.deathsByGenderAge().sumAges(Locality.TOTAL, gender, floorAge + 1, Population.MAX_AGE);

        /* последний отрезок в 11 дней */
        fw = new ForwardPopulationT();
        fw.setBirthRateTotal(0);
        fw.forward(p, mt, 0.03);
        deaths += fw.deathsByGenderAge().sumAges(Locality.TOTAL, gender, floorAge + 2, Population.MAX_AGE);

        Util.out(String.format("%s %d %.1f", gender.name(), floorAge, deaths / 1000));
    }

    /* ============================================================================================================================== */

    private void printActualDeaths(PopulationContext p1937, PopulationContext p1939_down) throws Exception
    {
        Util.out("===============================================================================");
        Util.out("");
        Util.out("Фактическое число смертей в наличном населении 1937-го года к переписи 1939 года");
        Util.out("для каждого пола и возрастов от 0-100 до 20-100 (возраст в 1937)");
        Util.out("");

        for (Gender gender : Gender.ThreeGenders)
        {
            for (int floorAge = FloorAgeBase; floorAge <= FloorAgeHigh; floorAge++)
                printActualDeaths(p1937, p1939_down, gender, floorAge);
        }
    }

    private void printActualDeaths(PopulationContext p1937, PopulationContext p1939_down, Gender gender, int floorAge) throws Exception
    {
        double v1937 = p1937.sumAges(Locality.TOTAL, gender, floorAge, Population.MAX_AGE);
        double v1939 = p1939_down.sumAges(Locality.TOTAL, gender, floorAge, Population.MAX_AGE);
        double deaths = v1937 - v1939;

        Util.out(String.format("%s %d %.1f", gender.name(), floorAge, deaths / 1000));
    }

    /* ========================================================================================================================= */

    private void display(CombinedMortalityTable mt, String title) throws Exception
    {
        for (Locality locality : Locality.AllLocalities)
            display(mt, locality, title);

        Util.noop();
    }

    private void display(CombinedMortalityTable mt, Locality locality, String title) throws Exception
    {
        double[] b = mt.getSingleTable(locality, Gender.BOTH).qx();
        double[] f = mt.getSingleTable(locality, Gender.FEMALE).qx();
        double[] m = mt.getSingleTable(locality, Gender.MALE).qx();

        ChartXYSPlineBasic chart = new ChartXYSPlineBasic("Смертность (qx) для " + title + " " + locality.name());
        chart.addSeries("BOTH", b);
        chart.addSeries("MALE", m);
        chart.addSeries("FEMALE", f);
        chart.defaultShapesVisible(false);
        chart.display();
    }
}
