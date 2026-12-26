package com.example.officeformatter;

import com.example.officeformatter.steps.PageSetupStep;
import com.example.officeformatter.steps.PageNumberingStep;
import com.example.officeformatter.steps.BodyTextStep;
import com.example.officeformatter.steps.HeadingsStep;
import com.example.officeformatter.steps.StructuralHeadingsStep;
import com.example.officeformatter.steps.ListsStep;
import com.example.officeformatter.steps.SourcesStep;
import com.example.officeformatter.steps.AppendicesStep;
import com.example.officeformatter.steps.ContentsStep;
import com.example.officeformatter.steps.FiguresStep;
import com.example.officeformatter.steps.ListingsStep;
import com.example.officeformatter.steps.HelpStep;
import com.example.officeformatter.util.MessageBoxes;
import com.example.officeformatter.util.Translations;
import com.sun.star.beans.PropertyValue;
import com.sun.star.frame.XDesktop;
import com.sun.star.frame.XDispatch;
import com.sun.star.frame.XDispatchProvider;
import com.sun.star.frame.XStatusListener;
import com.sun.star.lang.XComponent;
import com.sun.star.lang.XInitialization;
import com.sun.star.lang.XMultiComponentFactory;
import com.sun.star.lang.XServiceInfo;
import com.sun.star.lang.XSingleComponentFactory;
import com.sun.star.lib.uno.helper.Factory;
import com.sun.star.lib.uno.helper.WeakBase;
import com.sun.star.registry.XRegistryKey;
import com.sun.star.text.XTextDocument;
import com.sun.star.uno.UnoRuntime;
import com.sun.star.uno.XComponentContext;
import com.sun.star.util.URL;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.ArrayList;
import java.util.Locale;

/**
 * UNO component of the extension. Registered as a protocol handler: every menu item
 * in Addons.xcu points at "vnd.officeformatter.org:<Command>", and this class maps
 * the command to the list of steps to run.
 *
 * Commands: "FormatDocument" runs all formatting passes; named commands run one pass. Lists have
 * two optional indentation modes, and listing commands differ in whether a short listing may be
 * kept whole rather than cut at a page break.
 *
 * Note: there is no undo. Writer discards its undo history whenever a style is changed
 * through the API, and every step changes styles. Save the document before running.
 */
public final class DocumentFormatter extends WeakBase
        implements XServiceInfo, XDispatchProvider, XDispatch, XInitialization {

    private static final String IMPLEMENTATION_NAME = DocumentFormatter.class.getName();
    private static final String[] SERVICE_NAMES = { "com.sun.star.frame.ProtocolHandler" };
    private static final String URL_PREFIX = "vnd.officeformatter.org:";

    private static final Map<String, List<FormattingStep>> COMMANDS = buildCommands();

    private final XComponentContext xContext;
    public DocumentFormatter(XComponentContext context) {
        this.xContext = context;
    }

    private static Map<String, List<FormattingStep>> buildCommands() {
        FormattingStep pageSetup = new PageSetupStep();
        FormattingStep pageNumbering = new PageNumberingStep();
        FormattingStep bodyText = new BodyTextStep();
        FormattingStep headings = new HeadingsStep();
        FormattingStep structuralHeadings = new StructuralHeadingsStep();
        FormattingStep lists = new ListsStep();
        FormattingStep listsHalf = new ListsStep(ListsStep.LevelIndent.HALF);
        FormattingStep listsTab = new ListsStep(ListsStep.LevelIndent.TAB);
        FormattingStep sources = new SourcesStep();
        FormattingStep appendices = new AppendicesStep();
        ContentsStep contents = new ContentsStep();
        FormattingStep figures = new FiguresStep();
        FormattingStep listings = new ListingsStep();
        // The whole-listing mode leaves short listings intact when they do not fit at a page foot.
        FormattingStep listingsWhole = new ListingsStep(ListingsStep.ShortListing.WHOLE);
        FormattingStep help = new HelpStep();

        Map<String, List<FormattingStep>> commands = new LinkedHashMap<String, List<FormattingStep>>();
        // Run the page, paragraph, and structural formatting passes first. The contents must then
        // be materialized before listings are paginated, because its own layout affects page
        // boundaries. Listing titles and continuation lines can in turn change page numbers, so
        // run a final index refresh after listings (not a second full contents-formatting pass).
        commands.put("FormatDocument", Arrays.asList(pageSetup, pageNumbering, headings,
                structuralHeadings, lists, sources, appendices, bodyText, figures, contents, listings));
        commands.put("PageSetup", Arrays.asList(pageSetup));
        commands.put("PageNumbering", Arrays.asList(pageNumbering));
        commands.put("BodyText", Arrays.asList(bodyText));
        commands.put("Headings", Arrays.asList(headings));
        commands.put("StructuralHeadings", Arrays.asList(structuralHeadings));
        commands.put("Lists", Arrays.asList(lists));
        commands.put("ListsIndentHalf", Arrays.asList(listsHalf));
        commands.put("ListsIndentTab", Arrays.asList(listsTab));
        commands.put("Sources", Arrays.asList(sources));
        commands.put("Appendices", Arrays.asList(appendices));
        commands.put("Contents", Arrays.asList(contents));
        commands.put("Figures", Arrays.asList(figures));
        commands.put("Listings", Arrays.asList(listings));
        commands.put("ListingsWhole", Arrays.asList(listingsWhole));
        commands.put("Help", Arrays.asList(help));
        return commands;
    }

    private static String commandOf(URL url) {
        if (url.Complete != null && url.Complete.startsWith(URL_PREFIX)) {
            return url.Complete.substring(URL_PREFIX.length());
        }
        return null;
    }

    // ---- XInitialization ----
    public void initialize(Object[] args) {
        // nothing to initialise
    }

    // ---- XDispatchProvider ----
    public XDispatch queryDispatch(URL url, String targetFrameName, int searchFlags) {
        String command = commandOf(url);
        return command != null && COMMANDS.containsKey(command) ? this : null;
    }

    public XDispatch[] queryDispatches(com.sun.star.frame.DispatchDescriptor[] descriptors) {
        XDispatch[] result = new XDispatch[descriptors.length];
        for (int i = 0; i < descriptors.length; i++) {
            result[i] = queryDispatch(descriptors[i].FeatureURL, descriptors[i].FrameName,
                    descriptors[i].SearchFlags);
        }
        return result;
    }

    // ---- XDispatch ----
    public void dispatch(URL url, PropertyValue[] arguments) {
        String command = commandOf(url);
        List<FormattingStep> steps = command == null ? null : COMMANDS.get(command);
        if (steps == null) {
            return;
        }
        try {
            XTextDocument doc = null;
            if (steps.stream().anyMatch(FormattingStep::requiresDocument)) {
                doc = UnoRuntime.queryInterface(XTextDocument.class, currentComponent());
                if (doc == null) {
                    showMessage(Translations.text(xContext, "message.windowTitle"),
                            Translations.text(xContext, "message.notWriter"));
                    return;
                }
            }
            FormattingContext formattingContext = new FormattingContext(xContext, doc);
            List<String> timings = run(steps, formattingContext, "FormatDocument".equals(command));
            if (steps.stream().noneMatch(FormattingStep::providesFeedback)) {
                StringBuilder summary = new StringBuilder(Translations.text(formattingContext.language(), "message.done"));
                for (String timing : timings) {
                    summary.append("\n").append(timing);
                }
                showMessage(Translations.text(formattingContext.language(), "message.windowTitle"),
                        summary.toString());
            }
        } catch (Exception e) {
            String language = Translations.language(xContext);
            showMessage(Translations.text(language, "message.windowTitle"),
                    Translations.format(language, "message.formattingFailure", exceptionMessage(e)));
        }
    }

    private List<String> run(List<FormattingStep> steps, FormattingContext ctx, boolean refreshContentsAfter)
            throws Exception {
        List<String> timings = new ArrayList<String>();
        for (FormattingStep step : steps) {
            long start = System.nanoTime();
            try {
                step.apply(ctx);
                long elapsed = (System.nanoTime() - start) / 1_000_000L;
                timings.add(Translations.format(ctx, "message.stepTiming", step.title(ctx), elapsed));
            } catch (Exception e) {
                throw new Exception(Translations.format(ctx, "message.stepFailure", step.title(ctx), exceptionMessage(e)), e);
            }
        }
        if (refreshContentsAfter) {
            long start = System.nanoTime();
            try {
                new ContentsStep().refresh(ctx);
                long elapsed = (System.nanoTime() - start) / 1_000_000L;
                timings.add(Translations.format(ctx, "message.contentsRefreshTiming", elapsed));
            } catch (Exception e) {
                throw new Exception(Translations.format(ctx, "message.contentsFailure", exceptionMessage(e)), e);
            }
        }
        return timings;
    }

    public void addStatusListener(XStatusListener listener, URL url) {
        // no state to report
    }

    public void removeStatusListener(XStatusListener listener, URL url) {
        // no state to report
    }

    // ---- helpers ----
    private XComponent currentComponent() throws Exception {
        XMultiComponentFactory serviceManager = xContext.getServiceManager();
        Object desktop = serviceManager.createInstanceWithContext("com.sun.star.frame.Desktop", xContext);
        return UnoRuntime.queryInterface(XDesktop.class, desktop).getCurrentComponent();
    }

    private String exceptionMessage(Exception exception) {
        String detail = exception.toString();
        int separator = detail.indexOf(": ");
        if (separator > 0 && detail.substring(0, separator).indexOf('.') >= 0) {
            return detail.substring(separator + 2);
        }
        return detail;
    }

    private void showMessage(String title, String text) {
        MessageBoxes.showInfo(xContext, title, text);
    }

    // ---- XServiceInfo ----
    public String getImplementationName() {
        return IMPLEMENTATION_NAME;
    }

    public boolean supportsService(String serviceName) {
        for (String s : SERVICE_NAMES) {
            if (s.equals(serviceName)) {
                return true;
            }
        }
        return false;
    }

    public String[] getSupportedServiceNames() {
        return SERVICE_NAMES;
    }

    // ---- UNO component registration boilerplate ----
    public static XSingleComponentFactory __getComponentFactory(String implementationName) {
        if (implementationName.equals(IMPLEMENTATION_NAME)) {
            return Factory.createComponentFactory(DocumentFormatter.class, SERVICE_NAMES);
        }
        return null;
    }

    public static boolean __writeRegistryServiceInfo(XRegistryKey registryKey) {
        return Factory.writeRegistryServiceInfo(IMPLEMENTATION_NAME, SERVICE_NAMES, registryKey);
    }
}
