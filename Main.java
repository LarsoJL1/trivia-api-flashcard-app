import java.awt.BorderLayout;
import java.awt.CardLayout;
import java.awt.Color;
import java.awt.Component;
import java.awt.Dimension;
import java.awt.Font;
import java.awt.Graphics;
import java.awt.Graphics2D;
import java.awt.GridLayout;
import java.awt.RenderingHints;
import java.awt.Rectangle;
import java.awt.event.KeyAdapter;
import java.awt.event.KeyEvent;
import java.awt.event.MouseAdapter;
import java.awt.event.MouseEvent;
import java.io.IOException;
import java.net.URI;
import java.net.URLEncoder;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Base64;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CancellationException;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Consumer;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.prefs.Preferences;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import javax.swing.BorderFactory;
import javax.swing.Box;
import javax.swing.BoxLayout;
import javax.swing.JButton;
import javax.swing.JComboBox;
import javax.swing.DefaultListCellRenderer;
import javax.swing.JFrame;
import javax.swing.JLabel;
import javax.swing.JList;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JProgressBar;
import javax.swing.JScrollPane;
import javax.swing.JScrollBar;
import javax.swing.JSpinner;
import javax.swing.JTextField;
import javax.swing.SpinnerNumberModel;
import javax.swing.SwingConstants;
import javax.swing.SwingUtilities;
import javax.swing.Timer;
import javax.swing.UIManager;
import javax.swing.SwingWorker;
import javax.swing.plaf.basic.BasicComboBoxUI;
import javax.swing.plaf.basic.BasicScrollBarUI;
import javax.swing.plaf.basic.BasicSpinnerUI;

/**
 * Trivia Flashcard and Timed Quiz game.
 *
 * Category files are .txt files containing question|answer pairs.
 * They may be in the application folder or in a "categories" subfolder.
 */
public class Main extends JFrame {
    private static long lastApiRequestTime;
    private static Theme activeTheme = Theme.PINK;
    private static Color NAVY = activeTheme.heading;
    private static Color BLUE = activeTheme.primary;
    private static Color GREEN = activeTheme.success;
    private static Color RED = activeTheme.danger;
    private static Color CREAM = activeTheme.background;
    private static Color SURFACE = activeTheme.surface;
    private static Color INK = activeTheme.ink;
    private static Color MUTED = activeTheme.muted;
    private static Color OUTLINE = activeTheme.outline;
    private static Color GOLD = activeTheme.warning;

    private final JComboBox<CategoryChoice> flashcardCategoryPicker = new JComboBox<>();
    private final JComboBox<CategoryChoice> quizCategoryPicker = new JComboBox<>();
    private final JComboBox<Theme> themePicker = new JComboBox<>(Theme.values());
    private final JSpinner durationSpinner =
            new JSpinner(new SpinnerNumberModel(60, 10, 3600, 10));
    private final JSpinner questionCountSpinner =
            new JSpinner(new SpinnerNumberModel(10, 1, 50, 1));
    private final JLabel questionCountLimitLabel = new JLabel("Select a category first");
    private final LoadingIndicator flashcardLoading = new LoadingIndicator();
    private final LoadingIndicator timedQuizLoading = new LoadingIndicator();

    private final JPanel content = new JPanel(new CardLayout());
    private JPanel rootPanel;
    private final JLabel titleLabel = new JLabel("TRIVIA GAME");
    private final JLabel progressLabel = new JLabel("Card 0 of 0");
    private final JLabel timerLabel = new JLabel("Time: 0 sec");
    private final JLabel scoreLabel = new JLabel("Score: 0");

    private final JLabel questionLabel = new JLabel("", SwingConstants.CENTER);
    private final JLabel answerLabel = new JLabel("", SwingConstants.CENTER);
    private final JButton revealButton = makeButton("Reveal Answer", BLUE);
    private final JButton correctButton = makeButton("I Got It Right", GREEN);
    private final JButton wrongButton = makeButton("I Missed It", RED);

    private final JLabel timedQuestionLabel = new JLabel("", SwingConstants.CENTER);
    private final JLabel timedFeedbackLabel = new JLabel("", SwingConstants.CENTER);
    private final JTextField answerField = new JTextField();
    private final JButton submitButton = makeButton("Submit Answer", BLUE);
    private final JPanel multipleChoicePanel = new JPanel(new GridLayout(2, 2, 12, 12));
    private final JButton[] choiceButtons = new JButton[4];
    private JButton flashcardStartButton;
    private JButton timedQuizStartButton;
    private SwingWorker<List<Card>, String> liveQuestionWorker;

    private List<Card> deck = new ArrayList<>();
    private int cardIndex;
    private int correctCount;
    private int timedSecondsRemaining;
    private int questionCountMaximum;
    private boolean questionCountReady;
    private final Map<Integer, Integer> questionCountCache = new ConcurrentHashMap<>();
    private String timedQuizSessionToken;
    private String flashcardSessionToken;
    private SwingWorker<Integer, Void> questionCountWorker;
    private Timer countdownTimer;
    private Timer feedbackTimer;

    public Main() {
        super("Trivia Game");
        setDefaultCloseOperation(JFrame.EXIT_ON_CLOSE);
        setSize(820, 600);
        setMinimumSize(new Dimension(680, 520));
        setLocationRelativeTo(null);

        rootPanel = new JPanel(new BorderLayout());
        rootPanel.setBackground(CREAM);
        setContentPane(rootPanel);
        rootPanel.add(createTopBar(), BorderLayout.NORTH);
        rootPanel.add(content, BorderLayout.CENTER);

        content.add(createMainMenuPanel(), "menu");
        content.add(createFlashcardSetupPanel(), "flashcardSetup");
        content.add(createTimedSetupPanel(), "timedSetup");
        content.add(createFlashcardGamePanel(), "flashcards");
        content.add(createTimedGamePanel(), "timed");
        content.add(createSettingsPanel(), "settings");

        applyTheme(loadSavedTheme(), false);
        showPanel("menu");
        loadCategories();
        quizCategoryPicker.addActionListener(event -> updateQuestionCountLimit());
        updateQuestionCountLimit();
    }

    private JPanel createTopBar() {
        JPanel bar = new JPanel(new BorderLayout(16, 16));
        bar.setBackground(activeTheme.header);
        bar.setBorder(BorderFactory.createEmptyBorder(14, 18, 14, 18));

        titleLabel.setForeground(Color.WHITE);
        titleLabel.setFont(new Font("SansSerif", Font.BOLD, 22));
        bar.add(titleLabel, BorderLayout.WEST);
        return bar;
    }

    private JPanel createMainMenuPanel() {
        JPanel panel = centeredPanel();

        JLabel heading = heading("Choose how you want to play");
        JLabel subtitle = subtitle("Build your knowledge or challenge yourself against the clock");

        JPanel choices = new JPanel(new GridLayout(1, 2, 18, 0));
        choices.setOpaque(false);
        choices.setMaximumSize(new Dimension(640, 220));

        choices.add(createModeCard("Flashcards",
                "Reveal each answer and track what you remember.",
                BLUE, () -> showPanel("flashcardSetup")));
        choices.add(createModeCard("Timed Quiz",
                "Choose the right answer before time runs out.",
                GOLD, () -> showPanel("timedSetup")));

        panel.add(heading);
        panel.add(Box.createVerticalStrut(10));
        panel.add(subtitle);
        panel.add(Box.createVerticalStrut(36));
        panel.add(choices);
        panel.add(Box.createVerticalStrut(24));

        JButton settingsButton = makeButton("Settings", activeTheme.neutralButton);
        settingsButton.setAlignmentX(Component.CENTER_ALIGNMENT);
        settingsButton.setMaximumSize(new Dimension(180, 44));
        settingsButton.addActionListener(event -> {
            themePicker.setSelectedItem(activeTheme);
            showPanel("settings");
        });
        panel.add(settingsButton);
        return panel;
    }

    private JPanel createSettingsPanel() {
        JPanel panel = centeredPanel();
        panel.add(heading("Appearance"));
        panel.add(Box.createVerticalStrut(10));
        panel.add(subtitle("Choose a color theme for the game"));
        panel.add(Box.createVerticalStrut(30));

        JLabel themeLabel = new JLabel("Color theme");
        themeLabel.setAlignmentX(Component.CENTER_ALIGNMENT);
        themeLabel.setFont(new Font("SansSerif", Font.BOLD, 15));
        themeLabel.setForeground(INK);

        themePicker.setMaximumSize(new Dimension(360, 44));
        themePicker.setPreferredSize(new Dimension(360, 44));
        styleComboBox(themePicker);

        panel.add(themeLabel);
        panel.add(Box.createVerticalStrut(10));
        panel.add(themePicker);
        panel.add(Box.createVerticalStrut(24));

        JPanel buttons = new JPanel(new GridLayout(1, 2, 12, 0));
        buttons.setOpaque(false);
        buttons.setMaximumSize(new Dimension(420, 48));
        JButton backButton = makeButton("Back", activeTheme.neutralButton);
        backButton.addActionListener(event -> showPanel("menu"));
        JButton applyButton = makeButton("Apply Theme", BLUE);
        applyButton.addActionListener(event -> applySelectedTheme());
        buttons.add(backButton);
        buttons.add(applyButton);
        panel.add(buttons);
        return panel;
    }

    private JPanel createModeCard(String title, String description, Color color,
                                   Runnable action) {
        JPanel card = new SurfacePanel(SURFACE);
        card.setLayout(new BoxLayout(card, BoxLayout.Y_AXIS));
        card.setBorder(BorderFactory.createEmptyBorder(28, 26, 24, 26));

        JLabel cardTitle = new JLabel(title);
        cardTitle.setAlignmentX(Component.CENTER_ALIGNMENT);
        cardTitle.setFont(new Font("SansSerif", Font.BOLD, 25));
        cardTitle.setForeground(NAVY);

        JLabel cardDescription = new JLabel(
                "<html><center>" + escapeHtml(description) + "</center></html>");
        cardDescription.setAlignmentX(Component.CENTER_ALIGNMENT);
        cardDescription.setHorizontalAlignment(SwingConstants.CENTER);
        cardDescription.setMaximumSize(new Dimension(240, 56));
        cardDescription.setPreferredSize(new Dimension(240, 56));
        cardDescription.setForeground(MUTED);

        JButton start = makeButton("Select", color);
        start.setAlignmentX(Component.CENTER_ALIGNMENT);
        start.setMaximumSize(new Dimension(220, 44));
        start.addActionListener(event -> action.run());

        card.add(cardTitle);
        card.add(Box.createVerticalStrut(12));
        card.add(cardDescription);
        card.add(Box.createVerticalStrut(18));
        card.add(start);
        return card;
    }

    private JPanel createFlashcardSetupPanel() {
        JPanel panel = centeredPanel();
        panel.add(heading("Flashcard study"));
        panel.add(Box.createVerticalStrut(10));
        panel.add(subtitle("Choose a category"));
        panel.add(Box.createVerticalStrut(34));
        panel.add(stylePicker(flashcardCategoryPicker));
        panel.add(Box.createVerticalStrut(18));
        flashcardLoading.setCancelAction(() -> cancelApiLoad(false));
        flashcardLoading.setVisible(false);
        panel.add(flashcardLoading);
        panel.add(Box.createVerticalStrut(12));

        JPanel buttons = setupButtons(
                "Start Flashcards",
                BLUE,
                this::startFlashcards,
                "Back",
                () -> showPanel("menu"),
                false);
        panel.add(buttons);
        return panel;
    }

    private JPanel createTimedSetupPanel() {
        JPanel panel = centeredPanel();
        panel.add(heading("Timed quiz"));
        panel.add(Box.createVerticalStrut(10));
        panel.add(subtitle("Choose a category and seconds per question"));
        panel.add(Box.createVerticalStrut(28));
        panel.add(stylePicker(quizCategoryPicker));
        panel.add(Box.createVerticalStrut(18));

        JPanel countPanel = new JPanel();
        countPanel.setOpaque(false);
        JLabel countLabel = new JLabel("Number of questions:");
        countLabel.setFont(new Font("SansSerif", Font.BOLD, 15));
        countLabel.setForeground(INK);
        styleSpinner(questionCountSpinner);
        questionCountSpinner.setPreferredSize(new Dimension(100, 38));
        questionCountSpinner.setFont(new Font("SansSerif", Font.PLAIN, 16));
        questionCountSpinner.setBorder(BorderFactory.createLineBorder(OUTLINE));
        questionCountSpinner.setEnabled(false);
        JLabel questionSuffix = new JLabel("questions");
        questionSuffix.setForeground(MUTED);
        countPanel.add(countLabel);
        countPanel.add(questionCountSpinner);
        countPanel.add(questionSuffix);
        panel.add(countPanel);
        questionCountLimitLabel.setAlignmentX(Component.CENTER_ALIGNMENT);
        questionCountLimitLabel.setFont(new Font("SansSerif", Font.PLAIN, 13));
        questionCountLimitLabel.setForeground(MUTED);
        panel.add(Box.createVerticalStrut(4));
        panel.add(questionCountLimitLabel);
        panel.add(Box.createVerticalStrut(12));

        JPanel timePanel = new JPanel();
        timePanel.setOpaque(false);
        JLabel timeLabel = new JLabel("Time limit:");
        timeLabel.setFont(new Font("SansSerif", Font.BOLD, 15));
        timeLabel.setForeground(INK);
        styleSpinner(durationSpinner);
        durationSpinner.setPreferredSize(new Dimension(100, 38));
        durationSpinner.setFont(new Font("SansSerif", Font.PLAIN, 16));
        durationSpinner.setBorder(BorderFactory.createLineBorder(OUTLINE));
        durationSpinner.getEditor().getComponent(0).setBackground(SURFACE);
        JLabel secondsLabel = new JLabel("seconds");
        secondsLabel.setForeground(MUTED);
        timePanel.add(timeLabel);
        timePanel.add(durationSpinner);
        timePanel.add(secondsLabel);
        panel.add(timePanel);
        panel.add(Box.createVerticalStrut(18));
        timedQuizLoading.setCancelAction(() -> cancelApiLoad(true));
        timedQuizLoading.setVisible(false);
        panel.add(timedQuizLoading);
        panel.add(Box.createVerticalStrut(12));

        JPanel buttons = setupButtons(
                "Start Timed Quiz",
                GOLD,
                this::startTimedQuiz,
                "Back",
                () -> showPanel("menu"),
                true);
        panel.add(buttons);
        return panel;
    }

    private JPanel setupButtons(String startText, Color startColor,
                                Runnable startAction, String backText,
                                Runnable backAction, boolean timedQuiz) {
        JPanel buttons = new JPanel(new GridLayout(1, 2, 12, 0));
        buttons.setOpaque(false);
        buttons.setMaximumSize(new Dimension(420, 48));

        JButton back = makeButton(backText, activeTheme.neutralButton);
        back.addActionListener(event -> backAction.run());
        JButton start = makeButton(startText, startColor);
        start.addActionListener(event -> startAction.run());
        if (timedQuiz) {
            timedQuizStartButton = start;
        } else {
            flashcardStartButton = start;
        }
        buttons.add(back);
        buttons.add(start);
        return buttons;
    }

    private void styleSpinner(JSpinner spinner) {
        spinner.setUI(new BasicSpinnerUI() {
            @Override
            protected Component createNextButton() {
                return createSpinnerArrowButton(spinner, 1, "+");
            }

            @Override
            protected Component createPreviousButton() {
                return createSpinnerArrowButton(spinner, -1, "-");
            }
        });
    }

    private JButton createSpinnerArrowButton(JSpinner spinner, int direction, String text) {
        JButton button = new RoundedButton(text);
        button.setFont(new Font("SansSerif", Font.BOLD, 12));
        button.setForeground(INK);
        button.setBackground(SURFACE);
        button.setBorder(BorderFactory.createEmptyBorder(2, 6, 2, 6));
        button.setPreferredSize(new Dimension(24, 18));
        button.addActionListener(event -> {
            Object value = direction > 0
                    ? spinner.getNextValue()
                    : spinner.getPreviousValue();
            if (value != null) {
                spinner.setValue(value);
            }
        });
        return button;
    }

    private JPanel createFlashcardGamePanel() {
        JPanel panel = new JPanel(new BorderLayout(18, 18));
        panel.setBackground(CREAM);
        panel.setBorder(BorderFactory.createEmptyBorder(24, 34, 24, 34));
        panel.add(createSectionHeader(false,
                () -> quitToMenu("flashcards")), BorderLayout.NORTH);

        JPanel card = gameCard();
        JLabel questionTitle = new JLabel("QUESTION", SwingConstants.CENTER);
        questionTitle.setForeground(BLUE);
        questionTitle.setFont(new Font("SansSerif", Font.BOLD, 14));
        questionLabel.setFont(new Font("SansSerif", Font.BOLD, 27));
        questionLabel.setForeground(NAVY);
        answerLabel.setFont(new Font("SansSerif", Font.BOLD, 23));
        answerLabel.setForeground(GREEN);
        answerLabel.setVisible(false);

        JPanel labels = stackedLabels(questionLabel, answerLabel);
        card.add(questionTitle, BorderLayout.NORTH);
        card.add(scrollLabels(labels), BorderLayout.CENTER);
        panel.add(card, BorderLayout.CENTER);

        JPanel controls = new JPanel(new GridLayout(1, 3, 12, 0));
        controls.setOpaque(false);
        revealButton.addActionListener(event -> revealAnswer());
        correctButton.addActionListener(event -> recordFlashcardAnswer(true));
        wrongButton.addActionListener(event -> recordFlashcardAnswer(false));
        controls.add(revealButton);
        controls.add(wrongButton);
        controls.add(correctButton);
        panel.add(controls, BorderLayout.SOUTH);
        return panel;
    }

    private JPanel createTimedGamePanel() {
        JPanel panel = new JPanel(new BorderLayout(18, 18));
        panel.setBackground(CREAM);
        panel.setBorder(BorderFactory.createEmptyBorder(24, 34, 24, 34));
        panel.add(createSectionHeader(true,
                () -> quitToMenu("timed quiz")), BorderLayout.NORTH);

        JPanel card = gameCard();
        JLabel questionTitle = new JLabel("CHOOSE YOUR ANSWER", SwingConstants.CENTER);
        questionTitle.setForeground(GOLD);
        questionTitle.setFont(new Font("SansSerif", Font.BOLD, 14));
        timedQuestionLabel.setFont(new Font("SansSerif", Font.BOLD, 27));
        timedQuestionLabel.setForeground(NAVY);
        timedFeedbackLabel.setFont(new Font("SansSerif", Font.BOLD, 16));

        JPanel labels = new JPanel();
        labels.setLayout(new BoxLayout(labels, BoxLayout.Y_AXIS));
        labels.setOpaque(false);
        labels.add(timedQuestionLabel);
        labels.add(Box.createVerticalStrut(16));
        labels.add(timedFeedbackLabel);

        card.add(questionTitle, BorderLayout.NORTH);
        card.add(scrollLabels(labels), BorderLayout.CENTER);
        panel.add(card, BorderLayout.CENTER);

        JPanel answerPanel = new JPanel(new BorderLayout(12, 12));
        answerPanel.setOpaque(false);
        answerField.setFont(new Font("SansSerif", Font.PLAIN, 18));
        answerField.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(activeTheme.inputBorder, 1),
                BorderFactory.createEmptyBorder(9, 12, 9, 12)));
        submitButton.addActionListener(event -> submitTimedAnswer());
        answerField.addKeyListener(new KeyAdapter() {
            @Override
            public void keyPressed(KeyEvent event) {
                if (event.getKeyCode() == KeyEvent.VK_ENTER) {
                    submitTimedAnswer();
                }
            }
        });
        multipleChoicePanel.setOpaque(false);
        for (int i = 0; i < choiceButtons.length; i++) {
            choiceButtons[i] = makeButton("", BLUE);
            choiceButtons[i].setVisible(false);
            final int choiceIndex = i;
            choiceButtons[i].addActionListener(event ->
                    submitChoice(choiceIndex));
            multipleChoicePanel.add(choiceButtons[i]);
        }
        answerPanel.add(answerField, BorderLayout.NORTH);
        answerPanel.add(submitButton, BorderLayout.EAST);
        answerPanel.add(multipleChoicePanel, BorderLayout.CENTER);
        answerField.setVisible(false);
        submitButton.setVisible(false);
        panel.add(answerPanel, BorderLayout.SOUTH);
        return panel;
    }

    private JPanel gameCard() {
        JPanel card = new SurfacePanel(SURFACE);
        card.setLayout(new BorderLayout(12, 12));
        card.setBorder(BorderFactory.createEmptyBorder(30, 30, 30, 30));
        return card;
    }

    private JPanel createSectionHeader(boolean showTimer, Runnable exitAction) {
        JPanel header = new JPanel(new BorderLayout());
        header.setOpaque(false);

        JPanel attemptStatus = new JPanel();
        attemptStatus.setLayout(new BoxLayout(attemptStatus, BoxLayout.X_AXIS));
        attemptStatus.setOpaque(false);
        styleStatusPill(progressLabel);
        styleStatusPill(timerLabel);
        attemptStatus.add(progressLabel);
        if (showTimer) {
            attemptStatus.add(Box.createHorizontalStrut(18));
            attemptStatus.add(timerLabel);
        }

        JButton closeButton = new RoundedButton("X");
        closeButton.setFont(new Font("SansSerif", Font.BOLD, 16));
        closeButton.setForeground(INK);
        closeButton.setToolTipText("Exit this section");
        closeButton.setFocusPainted(false);
        closeButton.setBorder(BorderFactory.createEmptyBorder(4, 12, 4, 12));
        closeButton.setBackground(activeTheme.neutralButton);
        closeButton.setPreferredSize(new Dimension(38, 36));
        closeButton.addActionListener(event -> exitAction.run());

        header.add(attemptStatus, BorderLayout.WEST);
        header.add(closeButton, BorderLayout.EAST);
        return header;
    }

    private void styleStatusPill(JLabel label) {
        label.setForeground(INK);
        label.setFont(new Font("SansSerif", Font.BOLD, 13));
        label.setOpaque(true);
        label.setBackground(activeTheme.pillBackground);
        label.setBorder(BorderFactory.createEmptyBorder(7, 12, 7, 12));
    }

    private JPanel stackedLabels(JLabel... labels) {
        JPanel panel = new JPanel();
        panel.setLayout(new BoxLayout(panel, BoxLayout.Y_AXIS));
        panel.setOpaque(false);
        for (JLabel label : labels) {
            panel.add(label);
            panel.add(Box.createVerticalStrut(18));
        }
        return panel;
    }

    private JScrollPane scrollLabels(JPanel labels) {
        JScrollPane scroll = new JScrollPane(labels);
        scroll.setBorder(null);
        scroll.setOpaque(false);
        scroll.getViewport().setOpaque(false);
        styleScrollBar(scroll.getVerticalScrollBar());
        styleScrollBar(scroll.getHorizontalScrollBar());
        return scroll;
    }

    private void styleScrollBar(JScrollBar scrollBar) {
        scrollBar.setOpaque(false);
        scrollBar.setPreferredSize(new Dimension(10, 10));
        scrollBar.setUI(new BasicScrollBarUI() {
            @Override
            protected void paintTrack(Graphics graphics, javax.swing.JComponent component,
                                      Rectangle bounds) {
                graphics.setColor(activeTheme.background);
                graphics.fillRect(bounds.x, bounds.y, bounds.width, bounds.height);
            }

            @Override
            protected void paintThumb(Graphics graphics, javax.swing.JComponent component,
                                      Rectangle bounds) {
                if (!scrollBar.isEnabled() || bounds.width <= 0 || bounds.height <= 0) {
                    return;
                }
                Graphics2D g2 = (Graphics2D) graphics.create();
                g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING,
                        RenderingHints.VALUE_ANTIALIAS_ON);
                g2.setColor(activeTheme.outline);
                g2.fillRoundRect(bounds.x + 2, bounds.y + 2,
                        Math.max(1, bounds.width - 4), Math.max(1, bounds.height - 4),
                        8, 8);
                g2.dispose();
            }

            @Override
            protected JButton createDecreaseButton(int orientation) {
                return createHiddenScrollButton();
            }

            @Override
            protected JButton createIncreaseButton(int orientation) {
                return createHiddenScrollButton();
            }
        });
    }

    private JButton createHiddenScrollButton() {
        JButton button = new JButton();
        button.setPreferredSize(new Dimension(0, 0));
        button.setMinimumSize(new Dimension(0, 0));
        button.setMaximumSize(new Dimension(0, 0));
        button.setOpaque(false);
        button.setContentAreaFilled(false);
        button.setBorderPainted(false);
        return button;
    }

    private JPanel centeredPanel() {
        JPanel panel = new JPanel();
        panel.setLayout(new BoxLayout(panel, BoxLayout.Y_AXIS));
        panel.setBackground(CREAM);
        panel.setBorder(BorderFactory.createEmptyBorder(52, 100, 52, 100));
        return panel;
    }

    private JLabel heading(String text) {
        JLabel label = new JLabel(text);
        label.setAlignmentX(Component.CENTER_ALIGNMENT);
        label.setFont(new Font("SansSerif", Font.BOLD, 31));
        label.setForeground(NAVY);
        return label;
    }

    private JLabel subtitle(String text) {
        JLabel label = new JLabel(text);
        label.setAlignmentX(Component.CENTER_ALIGNMENT);
        label.setFont(new Font("SansSerif", Font.PLAIN, 16));
        label.setForeground(MUTED);
        return label;
    }

    private JComboBox<CategoryChoice> stylePicker(JComboBox<CategoryChoice> picker) {
        picker.setMaximumSize(new Dimension(420, 44));
        picker.setPreferredSize(new Dimension(420, 44));
        styleComboBox(picker);
        return picker;
    }

    private void styleComboBox(JComboBox<?> picker) {
        picker.setFont(new Font("SansSerif", Font.PLAIN, 16));
        picker.setForeground(INK);
        picker.setBackground(SURFACE);
        picker.setOpaque(true);
        picker.setEditable(false);
        picker.setFocusable(false);
        picker.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(OUTLINE),
                BorderFactory.createEmptyBorder(5, 9, 5, 9)));
        picker.setUI(new BasicComboBoxUI() {
            @Override
            public void paintCurrentValueBackground(Graphics graphics, Rectangle bounds,
                                                    boolean hasFocus) {
                graphics.setColor(activeTheme.surface);
                graphics.fillRect(bounds.x, bounds.y, bounds.width, bounds.height);
            }

            @Override
            protected JButton createArrowButton() {
                JButton arrow = new ThemeControlButton("v");
                arrow.setFont(new Font("SansSerif", Font.BOLD, 12));
                arrow.setForeground(INK);
                arrow.setBackground(SURFACE);
                arrow.setBorder(BorderFactory.createEmptyBorder(3, 8, 3, 8));
                arrow.setPreferredSize(new Dimension(32, 30));
                return arrow;
            }
        });
        picker.setRenderer(new DefaultListCellRenderer() {
            @Override
            public Component getListCellRendererComponent(JList<?> list, Object value,
                                                          int index, boolean isSelected,
                                                          boolean cellHasFocus) {
                super.getListCellRendererComponent(
                        list, value, index, isSelected, cellHasFocus);
                setFont(new Font("SansSerif", Font.PLAIN, 15));
                setForeground(isSelected ? NAVY : INK);
                setBackground(isSelected ? activeTheme.selection : SURFACE);
                setBorder(BorderFactory.createEmptyBorder(8, 10, 8, 10));
                return this;
            }
        });
        picker.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(OUTLINE),
                BorderFactory.createEmptyBorder(5, 9, 5, 9)));
    }

    private static JButton makeButton(String text, Color color) {
        JButton button = new RoundedButton(text);
        button.setFont(new Font("SansSerif", Font.BOLD, 15));
        button.setForeground(Color.BLACK);
        button.setBackground(soften(color));
        return button;
    }

    private static Color soften(Color color) {
        return new Color(
                color.getRed() + (255 - color.getRed()) * 3 / 5,
                color.getGreen() + (255 - color.getGreen()) * 3 / 5,
                color.getBlue() + (255 - color.getBlue()) * 3 / 5);
    }

    private Theme loadSavedTheme() {
        try {
            String saved = Preferences.userNodeForPackage(Main.class)
                    .get("theme", Theme.PINK.name());
            return Theme.valueOf(saved);
        } catch (IllegalArgumentException exception) {
            System.err.println("Unknown saved theme; using Pink.");
            return Theme.PINK;
        } catch (SecurityException exception) {
            System.err.println("Could not read saved theme: " + exception.getMessage());
            return Theme.PINK;
        }
    }

    private void applySelectedTheme() {
        Theme selected = (Theme) themePicker.getSelectedItem();
        if (selected == null) {
            return;
        }
        applyTheme(selected, true);
    }

    private void applyTheme(Theme next, boolean save) {
        Theme previous = activeTheme;
        activeTheme = next;
        NAVY = next.heading;
        BLUE = next.primary;
        GREEN = next.success;
        RED = next.danger;
        CREAM = next.background;
        SURFACE = next.surface;
        INK = next.ink;
        MUTED = next.muted;
        OUTLINE = next.outline;
        GOLD = next.warning;

        recolorComponentTree(rootPanel, previous, next);
        answerField.setCaretColor(next.primary);
        answerField.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(next.inputBorder, 1),
                BorderFactory.createEmptyBorder(9, 12, 9, 12)));
        flashcardCategoryPicker.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(next.outline),
                BorderFactory.createEmptyBorder(5, 9, 5, 9)));
        quizCategoryPicker.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(next.outline),
                BorderFactory.createEmptyBorder(5, 9, 5, 9)));
        themePicker.setBorder(BorderFactory.createCompoundBorder(
                BorderFactory.createLineBorder(next.outline),
                BorderFactory.createEmptyBorder(5, 9, 5, 9)));
        durationSpinner.setBorder(BorderFactory.createLineBorder(next.outline));
        questionCountSpinner.setBorder(BorderFactory.createLineBorder(next.outline));
        themePicker.setSelectedItem(next);
        rootPanel.revalidate();
        rootPanel.repaint();

        if (save) {
            try {
                Preferences.userNodeForPackage(Main.class).put("theme", next.name());
            } catch (SecurityException exception) {
                JOptionPane.showMessageDialog(this,
                        "The theme was applied, but could not be saved:\n" +
                                exception.getMessage(),
                        "Settings Not Saved",
                        JOptionPane.WARNING_MESSAGE);
            }
        }
    }

    private void recolorComponentTree(Component component, Theme previous, Theme next) {
        if (component instanceof javax.swing.JComponent) {
            javax.swing.JComponent swingComponent = (javax.swing.JComponent) component;
            Color background = component.getBackground();
            if (background != null) {
                component.setBackground(mapThemeColor(background, previous, next, false));
            }
            Color foreground = component.getForeground();
            if (foreground != null) {
                component.setForeground(mapThemeColor(foreground, previous, next, true));
            }
        }

        if (component instanceof JComboBox<?>) {
            JComboBox<?> picker = (JComboBox<?>) component;
            picker.setBackground(next.surface);
            picker.setForeground(next.ink);
        } else if (component instanceof JTextField) {
            JTextField field = (JTextField) component;
            field.setBackground(next.surface);
            field.setForeground(next.ink);
            field.setCaretColor(next.primary);
            field.setDisabledTextColor(next.ink);
            field.setSelectionColor(next.selection);
            field.setSelectedTextColor(next.ink);
        }

        if (component instanceof java.awt.Container) {
            for (Component child : ((java.awt.Container) component).getComponents()) {
                recolorComponentTree(child, previous, next);
            }
        }
    }

    private Color mapThemeColor(Color color, Theme previous, Theme next,
                                boolean foreground) {
        if (foreground) {
            if (color.equals(previous.heading)) return next.heading;
            if (color.equals(previous.ink)) return next.ink;
            if (color.equals(previous.muted)) return next.muted;
            if (color.equals(previous.primary)) return next.primary;
            if (color.equals(previous.success)) return next.success;
            if (color.equals(previous.danger)) return next.danger;
            if (color.equals(previous.warning)) return next.warning;
            return color;
        }

        if (color.equals(previous.background)) return next.background;
        if (color.equals(previous.surface)) return next.surface;
        if (color.equals(previous.header)) return next.header;
        if (color.equals(previous.heading)) return next.heading;
        if (color.equals(previous.primary)) return next.primary;
        if (color.equals(previous.success)) return next.success;
        if (color.equals(previous.danger)) return next.danger;
        if (color.equals(previous.warning)) return next.warning;
        if (color.equals(previous.neutralButton)) return next.neutralButton;
        if (color.equals(previous.pillBackground)) return next.pillBackground;
        if (color.equals(previous.selection)) return next.selection;
        if (color.equals(soften(previous.primary))) return soften(next.primary);
        if (color.equals(soften(previous.success))) return soften(next.success);
        if (color.equals(soften(previous.danger))) return soften(next.danger);
        if (color.equals(soften(previous.warning))) return soften(next.warning);
        if (color.equals(soften(previous.neutralButton))) return soften(next.neutralButton);
        return color;
    }

    private void loadCategories() {
        flashcardCategoryPicker.removeAllItems();
        quizCategoryPicker.removeAllItems();
        CategoryChoice prompt = new CategoryChoice("Choose a category...", new ArrayList<>(), -3);
        flashcardCategoryPicker.addItem(prompt);
        quizCategoryPicker.addItem(prompt);

        List<Category> categories = loadCategoriesFromDisk();

        if (categories.isEmpty()) {
            CategoryChoice empty = new CategoryChoice("No local cards found", new ArrayList<>());
            flashcardCategoryPicker.addItem(empty);
            quizCategoryPicker.addItem(empty);
        } else {
            List<Card> allCards = categories.stream()
                    .flatMap(category -> category.cards.stream())
                    .collect(Collectors.toList());
            CategoryChoice mixed = new CategoryChoice(
                    "Local Mixed - All Categories (" + allCards.size() + " cards)", allCards);
            flashcardCategoryPicker.addItem(mixed);
            quizCategoryPicker.addItem(mixed);

            for (Category category : categories) {
                CategoryChoice choice = new CategoryChoice(
                        category.name + " (" + category.cards.size() + " cards)",
                        category.cards);
                flashcardCategoryPicker.addItem(choice);
                quizCategoryPicker.addItem(choice);
            }
        }

        CategoryChoice loading = new CategoryChoice("Loading live categories...", new ArrayList<>(),
                -2);
        flashcardCategoryPicker.addItem(loading);
        quizCategoryPicker.addItem(loading);
        loadLiveCategories();
    }

    private void loadLiveCategories() {
        SwingWorker<List<CategoryChoice>, Void> worker =
                new SwingWorker<List<CategoryChoice>, Void>() {
                    @Override
                    protected List<CategoryChoice> doInBackground() throws Exception {
                        String json = getApiResponse("https://opentdb.com/api_category.php");
                        List<CategoryChoice> choices = new ArrayList<>();
                        choices.add(new CategoryChoice("Live Mixed - All Categories", new ArrayList<>(), 0));

                        Pattern pattern = Pattern.compile("\\{\"id\":(\\d+),\"name\":\"([^\"]+)\"}");
                        Matcher matcher = pattern.matcher(json);
                        while (matcher.find()) {
                            int id = Integer.parseInt(matcher.group(1));
                            choices.add(new CategoryChoice(
                                    "Live: " + matcher.group(2), new ArrayList<>(), id));
                        }
                        return choices;
                    }

                    @Override
                    protected void done() {
                        try {
                            List<CategoryChoice> liveChoices = get();
                            while (flashcardCategoryPicker.getItemAt(
                                    flashcardCategoryPicker.getItemCount() - 1).apiCategoryId == -2) {
                                flashcardCategoryPicker.removeItemAt(
                                        flashcardCategoryPicker.getItemCount() - 1);
                            }
                            while (quizCategoryPicker.getItemCount() > 0 &&
                                    quizCategoryPicker.getItemAt(
                                            quizCategoryPicker.getItemCount() - 1).apiCategoryId == -2) {
                                quizCategoryPicker.removeItemAt(
                                        quizCategoryPicker.getItemCount() - 1);
                            }
                            int flashcardInsertIndex = 1;
                            for (int i = 0; i < liveChoices.size(); i++) {
                                CategoryChoice liveChoice = liveChoices.get(i);
                                if (liveChoice.apiCategoryId != 0) {
                                    flashcardCategoryPicker.insertItemAt(
                                            liveChoice, flashcardInsertIndex++);
                                }
                                quizCategoryPicker.insertItemAt(liveChoice, i + 1);
                            }
                            flashcardCategoryPicker.setSelectedIndex(1);
                            quizCategoryPicker.setSelectedIndex(1);
                        } catch (Exception exception) {
                            removeLoadingCategoryPlaceholders();
                        }
                    }
                };
        worker.execute();
    }

    private void removeLoadingCategoryPlaceholders() {
        for (int i = flashcardCategoryPicker.getItemCount() - 1; i >= 0; i--) {
            if (flashcardCategoryPicker.getItemAt(i).apiCategoryId == -2) {
                flashcardCategoryPicker.removeItemAt(i);
            }
        }
        for (int i = quizCategoryPicker.getItemCount() - 1; i >= 0; i--) {
            if (quizCategoryPicker.getItemAt(i).apiCategoryId == -2) {
                quizCategoryPicker.removeItemAt(i);
            }
        }
    }

    private void updateQuestionCountLimit() {
        CategoryChoice choice = (CategoryChoice) quizCategoryPicker.getSelectedItem();
        if (questionCountWorker != null && !questionCountWorker.isDone()) {
            questionCountWorker.cancel(true);
        }

        if (choice == null || choice.apiCategoryId == -2 || choice.apiCategoryId == -3) {
            setQuestionCountLimit(0, "Select a category to see its question limit");
            return;
        }

        if (choice.apiCategoryId < 0) {
            int count = choice.cards.size();
            setQuestionCountLimit(count, "Maximum available: " + count);
            return;
        }

        if (choice.apiCategoryId == 0) {
            setQuestionCountLimit(49, "Maximum per round: 49 (API limit)");
            return;
        }

        Integer cachedCount = questionCountCache.get(choice.apiCategoryId);
        if (cachedCount != null) {
            setApiCategoryQuestionLimit(cachedCount);
            return;
        }

        SpinnerNumberModel model = (SpinnerNumberModel) questionCountSpinner.getModel();
        int currentValue = ((Number) model.getValue()).intValue();
        model.setMaximum(50);
        model.setValue(Math.min(currentValue, 50));
        questionCountMaximum = 50;
        questionCountReady = false;
        questionCountSpinner.setEnabled(true);
        questionCountLimitLabel.setText("Checking available questions...");
        if (timedQuizStartButton != null) {
            timedQuizStartButton.setEnabled(false);
        }
        questionCountWorker = new SwingWorker<Integer, Void>() {
            @Override
            protected Integer doInBackground() throws Exception {
                return fetchLiveQuestionCount(choice.apiCategoryId);
            }

            @Override
            protected void done() {
                if (isCancelled() ||
                        quizCategoryPicker.getSelectedItem() != choice) {
                    return;
                }
                try {
                    int total = get();
                    questionCountCache.put(choice.apiCategoryId, total);
                    setApiCategoryQuestionLimit(total);
                } catch (Exception exception) {
                    Throwable cause = exception.getCause();
                    String message = cause == null
                            ? exception.getMessage() : cause.getMessage();
                    setQuestionCountLimit(0,
                            "Could not check category count: " + message +
                                    ". Select the category again to retry.");
                }
            }
        };
        questionCountWorker.execute();
    }

    private void setApiCategoryQuestionLimit(int total) {
        int maximum = Math.min(total, 50);
        String message = total > 50
                ? total + " questions available; up to 50 per round (API limit)"
                : "Maximum available: " + maximum;
        setQuestionCountLimit(maximum, message);
    }

    private void setQuestionCountLimit(int maximum, String message) {
        questionCountMaximum = maximum;
        questionCountReady = maximum > 0;
        SpinnerNumberModel model = (SpinnerNumberModel) questionCountSpinner.getModel();
        int safeMaximum = Math.max(1, maximum);
        int currentValue = ((Number) model.getValue()).intValue();
        model.setMaximum(safeMaximum);
        model.setValue(Math.max(1, Math.min(currentValue, safeMaximum)));
        questionCountSpinner.setEnabled(questionCountReady);
        if (timedQuizStartButton != null) {
            timedQuizStartButton.setEnabled(questionCountReady);
        }
        questionCountLimitLabel.setText(message);
    }

    private int fetchLiveQuestionCount(int categoryId)
            throws IOException, InterruptedException {
        String countUrl = "https://opentdb.com/api_count.php"
                + (categoryId > 0 ? "?category=" + categoryId : "");
        String json = getApiResponse(countUrl);
        Pattern countPattern = Pattern.compile(
                categoryId > 0
                        ? "\"total_question_count\":(\\d+)"
                        : "\"total_num_of_questions\":(\\d+)");
        Matcher matcher = countPattern.matcher(json);
        if (!matcher.find()) {
            throw new IOException("The trivia service did not provide a question count.");
        }
        return Integer.parseInt(matcher.group(1));
    }

    private List<Card> fetchLiveCards(int categoryId, int amount)
            throws IOException, InterruptedException {
        return fetchLiveCards(categoryId, amount, getLiveSessionToken(false));
    }

    private List<Card> fetchLiveCards(int categoryId, int amount, String token)
            throws IOException, InterruptedException {
        String categoryParameter = categoryId > 0 ? "&category=" + categoryId : "";
        String activeToken = token == null ? getLiveSessionToken(false) : token;
        List<Card> cards = new ArrayList<>();
        Set<String> seenQuestions = new HashSet<>();
        int attempts = 0;
        boolean tokenReset = false;
        while (cards.size() < amount && attempts < 4) {
            attempts++;
            int requested = amount - cards.size();
            String url = "https://opentdb.com/api.php?amount=" + requested
                    + categoryParameter + "&token="
                    + URLEncoder.encode(activeToken, StandardCharsets.UTF_8)
                    + "&encode=base64";
            String json = getApiResponse(url);
            Matcher responseCode = Pattern.compile("\"response_code\":(\\d+)")
                    .matcher(json);
            if (responseCode.find()) {
                int code = Integer.parseInt(responseCode.group(1));
                if (code == 4 && !tokenReset) {
                    resetLiveSessionToken(activeToken, false);
                    cards.clear();
                    seenQuestions.clear();
                    attempts = 0;
                    tokenReset = true;
                    continue;
                }
                if (code != 0) {
                    throw new IOException("The trivia service could not provide " +
                            requested + " questions (response code " +
                            code + ").");
                }
            }

            List<Card> batch = parseLiveCards(json);
            int before = cards.size();
            for (Card card : batch) {
                if (seenQuestions.add(normalizeAnswer(card.question))) {
                    cards.add(card);
                    if (cards.size() == amount) {
                        break;
                    }
                }
            }
            if (cards.size() == before) {
                if (!tokenReset) {
                    resetLiveSessionToken(activeToken, false);
                    cards.clear();
                    seenQuestions.clear();
                    attempts = 0;
                    tokenReset = true;
                    continue;
                }
                break;
            }
        }
        if (cards.size() != amount) {
            throw new IOException("Requested " + amount +
                    " questions, but the trivia service supplied only " +
                    cards.size() + " distinct questions.");
        }
        return cards;
    }

    private synchronized String getLiveSessionToken(boolean flashcards)
            throws IOException, InterruptedException {
        String cachedToken = flashcards
                ? flashcardSessionToken : timedQuizSessionToken;
        if (cachedToken != null) {
            return cachedToken;
        }
        String json = getApiResponse(
                "https://opentdb.com/api_token.php?command=request");
        Matcher tokenMatcher = Pattern.compile("\"token\":\"([^\"]+)\"")
                .matcher(json);
        if (!tokenMatcher.find()) {
            throw new IOException("The trivia service did not provide a session token.");
        }
        String token = tokenMatcher.group(1);
        if (flashcards) {
            flashcardSessionToken = token;
        } else {
            timedQuizSessionToken = token;
        }
        return token;
    }

    private synchronized void resetLiveSessionToken(String token, boolean flashcards)
            throws IOException, InterruptedException {
        String resetUrl = "https://opentdb.com/api_token.php?command=reset&token="
                + URLEncoder.encode(token, StandardCharsets.UTF_8);
        String json = getApiResponse(resetUrl);
        Matcher responseCode = Pattern.compile("\"response_code\":(\\d+)")
                .matcher(json);
        if (!responseCode.find() || Integer.parseInt(responseCode.group(1)) != 0) {
            throw new IOException("The trivia service could not reset the session token.");
        }
        if (flashcards) {
            flashcardSessionToken = token;
        } else {
            timedQuizSessionToken = token;
        }
    }

    private List<Card> fetchAllLiveCards(int categoryId,
                                         Consumer<String> progress)
            throws IOException, InterruptedException {
        progress.accept("Checking the number of available questions...");
        Integer cachedCount = categoryId > 0
                ? questionCountCache.get(categoryId) : null;
        int total = cachedCount == null
                ? fetchLiveQuestionCount(categoryId) : cachedCount;
        if (total <= 0) {
            throw new IOException("There are no questions available in this category.");
        }
        questionCountCache.put(categoryId, total);

        progress.accept("Preparing a session to avoid repeated questions...");
        String token = getLiveSessionToken(true);

        List<Card> cards = new ArrayList<>();
        Set<String> seenQuestions = new HashSet<>();
        while (cards.size() < total) {
            int requested = Math.min(50, total - cards.size());
            String categoryParameter = categoryId > 0
                    ? "&category=" + categoryId : "";
            String url = "https://opentdb.com/api.php?amount=" + requested
                    + categoryParameter + "&token="
                    + URLEncoder.encode(token, StandardCharsets.UTF_8)
                    + "&encode=base64";
            String json = getApiResponse(url);
            Matcher responseCode = Pattern.compile("\"response_code\":(\\d+)")
                    .matcher(json);
            if (responseCode.find()) {
                int code = Integer.parseInt(responseCode.group(1));
                if (code == 1 || code == 4) {
                    if (code == 4) {
                        invalidateLiveSessionToken(token, true);
                    }
                    break;
                }
                if (code != 0) {
                    throw new IOException("The trivia service could not provide " +
                            "more questions (response code " + code + ").");
                }
            }

            List<Card> batch = parseLiveCards(json);
            int previousSize = cards.size();
            for (Card card : batch) {
                if (seenQuestions.add(normalizeAnswer(card.question))) {
                    cards.add(card);
                }
            }
            if (cards.size() == previousSize) {
                throw new IOException("The trivia service returned no new questions. " +
                        "Loaded " + cards.size() + " of " + total + ".");
            }
            progress.accept("Loaded " + cards.size() + " of " + total +
                    " available questions...");
        }
        if (cards.isEmpty()) {
            throw new IOException("The trivia service did not return any questions.");
        }
        return cards;
    }

    private synchronized void invalidateLiveSessionToken(String token,
                                                         boolean flashcards) {
        if (flashcards && token.equals(flashcardSessionToken)) {
            flashcardSessionToken = null;
        } else if (!flashcards && token.equals(timedQuizSessionToken)) {
            timedQuizSessionToken = null;
        }
    }

    private List<Card> parseLiveCards(String json) {
        List<Card> cards = new ArrayList<>();
        Pattern recordPattern = Pattern.compile(
                "\"question\":\"([^\"]+)\".*?\"correct_answer\":\"([^\"]+)\".*?"
                        + "\"incorrect_answers\":\\[([^\\]]*)\\]",
                Pattern.DOTALL);
        Matcher records = recordPattern.matcher(json);
        while (records.find()) {
            String question = decodeBase64(records.group(1));
            String answer = decodeBase64(records.group(2));
            List<String> choices = new ArrayList<>();
            choices.add(answer);

            Pattern encodedChoicePattern = Pattern.compile("\"([^\"]+)\"");
            Matcher encodedChoices = encodedChoicePattern.matcher(records.group(3));
            while (encodedChoices.find()) {
                String choice = decodeBase64(encodedChoices.group(1));
                if (!choice.isBlank()) {
                    choices.add(choice);
                }
            }
            if (!question.isBlank() && !answer.isBlank() && choices.size() >= 2) {
                cards.add(new Card(question, answer, choices));
            }
        }
        return cards;
    }

    private static synchronized String getApiResponse(String url)
            throws IOException, InterruptedException {
        HttpClient client = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(15))
                .build();
        HttpRequest request = HttpRequest.newBuilder(URI.create(url))
                .timeout(Duration.ofSeconds(20))
                .header("Accept", "application/json")
                .GET()
                .build();

        for (int attempt = 0; attempt < 3; attempt++) {
            long waitMillis = 5200 - (System.currentTimeMillis() - lastApiRequestTime);
            if (lastApiRequestTime > 0 && waitMillis > 0) {
                Thread.sleep(waitMillis);
            }
            lastApiRequestTime = System.currentTimeMillis();

            HttpResponse<String> response = client.send(
                    request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() == 429) {
                if (attempt == 2) {
                    throw new IOException(
                            "Open Trivia DB is rate limiting requests. Please wait a few seconds and try again.");
                }
                Thread.sleep(retryAfterMillis(response));
                continue;
            }
            if (response.statusCode() != 200) {
                throw new IOException("HTTP " + response.statusCode());
            }

            String body = response.body();
            Matcher responseCode = Pattern.compile("\"response_code\":(\\d+)")
                    .matcher(body);
            if (responseCode.find() && Integer.parseInt(responseCode.group(1)) == 5) {
                if (attempt == 2) {
                    throw new IOException(
                            "Open Trivia DB is rate limiting requests. Please wait a few seconds and try again.");
                }
                Thread.sleep(5200);
                continue;
            }
            return body;
        }
        throw new IOException("Could not retrieve trivia data after retries.");
    }

    private static long retryAfterMillis(HttpResponse<?> response) {
        try {
            long seconds = Long.parseLong(
                    response.headers().firstValue("Retry-After").orElse("5"));
            return Math.max(1000, (seconds * 1000) + 250);
        } catch (NumberFormatException exception) {
            return 5200;
        }
    }

    private static String decodeBase64(String value) {
        try {
            return new String(Base64.getDecoder().decode(value), StandardCharsets.UTF_8).trim();
        } catch (IllegalArgumentException exception) {
            return "";
        }
    }

    private void startFlashcards() {
        stopTimers();
        CategoryChoice choice = (CategoryChoice) flashcardCategoryPicker.getSelectedItem();
        if (!validChoice(choice)) {
            return;
        }
        if (choice.apiCategoryId >= 0) {
            fetchAndStart(choice, false, 0);
            return;
        }
        deck = new ArrayList<>(choice.cards);
        Collections.shuffle(deck);
        cardIndex = 0;
        correctCount = 0;
        titleLabel.setText("FLASHCARDS");
        updateStatus();
        showFlashcard();
        showPanel("flashcards");
    }

    private void setApiLoading(boolean timedMode, boolean loading, int amount) {
        LoadingIndicator indicator = timedMode ? timedQuizLoading : flashcardLoading;
        JButton startButton = timedMode ? timedQuizStartButton : flashcardStartButton;
        indicator.setLoading(loading, amount);
        if (startButton != null) {
            startButton.setEnabled(!loading);
        }
        if (indicator.getParent() != null) {
            indicator.getParent().revalidate();
            indicator.getParent().repaint();
        }
    }

    private void cancelApiLoad(boolean timedMode) {
        if (liveQuestionWorker != null && !liveQuestionWorker.isDone()) {
            liveQuestionWorker.cancel(true);
        }
        setApiLoading(timedMode, false, 0);
    }

    private void fetchAndStart(CategoryChoice choice, boolean timedMode, int amount) {
        setApiLoading(timedMode, true, amount);
        SwingWorker<List<Card>, String> worker =
                new SwingWorker<List<Card>, String>() {
                    @Override
                    protected List<Card> doInBackground()
                            throws Exception {
                        return timedMode
                                ? fetchLiveCards(choice.apiCategoryId, amount)
                                : fetchAllLiveCards(
                                        choice.apiCategoryId, this::publishProgress);
                    }

                    private void publishProgress(String message) {
                        publish(message);
                    }

                    @Override
                    protected void process(List<String> messages) {
                        if (!messages.isEmpty()) {
                            LoadingIndicator indicator = timedMode
                                    ? timedQuizLoading : flashcardLoading;
                            indicator.setMessage(messages.get(messages.size() - 1));
                        }
                    }

                    @Override
                    protected void done() {
                        setApiLoading(timedMode, false, amount);
                        if (liveQuestionWorker == this) {
                            liveQuestionWorker = null;
                        }
                        if (isCancelled()) {
                            return;
                        }
                        try {
                            List<Card> loadedCards = get();
                            if (timedMode && loadedCards.size() != amount) {
                                throw new IOException("Requested " + amount +
                                        " questions but received " + loadedCards.size() + ".");
                            }
                            deck = new ArrayList<>(loadedCards);
                            Collections.shuffle(deck);
                            cardIndex = 0;
                            correctCount = 0;
                            timedSecondsRemaining = (Integer) durationSpinner.getValue();
                            if (timedMode) {
                                titleLabel.setText("TIMED QUIZ");
                                updateStatus();
                                showTimedCard();
                                showPanel("timed");
                                answerField.requestFocusInWindow();
                            } else {
                                titleLabel.setText("FLASHCARDS");
                                updateStatus();
                                showFlashcard();
                                showPanel("flashcards");
                            }
                        } catch (CancellationException exception) {
                            return;
                        } catch (Exception exception) {
                            Throwable cause = exception.getCause();
                            String message = cause == null ?
                                    exception.getMessage() : cause.getMessage();
                            JOptionPane.showMessageDialog(Main.this,
                                    "Could not load live trivia:\n" +
                                            message,
                                    "Live Trivia Error",
                                    JOptionPane.ERROR_MESSAGE);
                        }
                    }
                };
        liveQuestionWorker = worker;
        worker.execute();
    }

    private void showFlashcard() {
        if (cardIndex >= deck.size()) {
            finishFlashcards();
            return;
        }
        Card card = deck.get(cardIndex);
        questionLabel.setText(htmlCard(card.question));
        answerLabel.setText("<html><div style='width:520px;text-align:center'>Answer: " +
                escapeHtml(card.answer) + "</div></html>");
        answerLabel.setVisible(false);
        revealButton.setEnabled(true);
        correctButton.setEnabled(false);
        wrongButton.setEnabled(false);
        updateStatus();
    }

    private void revealAnswer() {
        answerLabel.setVisible(true);
        revealButton.setEnabled(false);
        correctButton.setEnabled(true);
        wrongButton.setEnabled(true);
    }

    private void recordFlashcardAnswer(boolean correct) {
        if (correct) {
            correctCount++;
        }
        cardIndex++;
        updateStatus();
        showFlashcard();
    }

    private void finishFlashcards() {
        JOptionPane.showMessageDialog(this,
                "Final Score: " + correctCount + "/" + deck.size(),
                "Flashcard Round Complete",
                JOptionPane.INFORMATION_MESSAGE);
        showPanel("flashcardSetup");
        resetStatus();
    }

    private void startTimedQuiz() {
        stopTimers();
        CategoryChoice choice = (CategoryChoice) quizCategoryPicker.getSelectedItem();
        if (!validChoice(choice)) {
            return;
        }
        try {
            questionCountSpinner.commitEdit();
        } catch (java.text.ParseException exception) {
            JOptionPane.showMessageDialog(this,
                    "Enter a valid whole number of questions.",
                    "Invalid Question Count",
                    JOptionPane.WARNING_MESSAGE);
            return;
        }
        if (!questionCountReady) {
            JOptionPane.showMessageDialog(this,
                    "The question limit is not ready yet. Wait for the category limit to load.",
                    "Question Limit Unavailable",
                    JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        int selectedQuestionCount =
                ((Number) questionCountSpinner.getValue()).intValue();
        if (selectedQuestionCount > questionCountMaximum) {
            JOptionPane.showMessageDialog(this,
                    "Choose no more than " + questionCountMaximum + " questions.",
                    "Question Limit Exceeded",
                    JOptionPane.INFORMATION_MESSAGE);
            return;
        }
        if (choice.apiCategoryId >= 0) {
            fetchAndStart(choice, true, selectedQuestionCount);
            return;
        }

        deck = new ArrayList<>(choice.cards);
        Collections.shuffle(deck);
        if (deck.size() > selectedQuestionCount) {
            deck = new ArrayList<>(deck.subList(0, selectedQuestionCount));
        }
        cardIndex = 0;
        correctCount = 0;
        timedSecondsRemaining = (Integer) durationSpinner.getValue();
        titleLabel.setText("TIMED QUIZ");
        updateStatus();
        showTimedCard();
        showPanel("timed");
        answerField.requestFocusInWindow();
    }

    private void showTimedCard() {
        if (cardIndex >= deck.size()) {
            finishTimedQuiz();
            return;
        }
        Card card = deck.get(cardIndex);
        timedFeedbackLabel.setText("");
        timedFeedbackLabel.setForeground(GREEN);
        timedQuestionLabel.setText(htmlCard(card.question));
        if (card.choices.isEmpty()) {
            answerField.setVisible(true);
            submitButton.setVisible(true);
            multipleChoicePanel.setVisible(false);
            answerField.setText("");
            answerField.setEnabled(true);
            submitButton.setEnabled(true);
        } else {
            answerField.setVisible(false);
            submitButton.setVisible(false);
            multipleChoicePanel.setVisible(true);
            List<String> shuffledChoices = new ArrayList<>(card.choices);
            Collections.shuffle(shuffledChoices);
            for (int i = 0; i < choiceButtons.length; i++) {
                boolean hasChoice = i < shuffledChoices.size();
                choiceButtons[i].setVisible(hasChoice);
                choiceButtons[i].setEnabled(true);
                choiceButtons[i].setBackground(soften(BLUE));
                if (hasChoice) {
                    choiceButtons[i].setText("<html><div style='text-align:center'>"
                            + escapeHtml(shuffledChoices.get(i)) + "</div></html>");
                    choiceButtons[i].putClientProperty("choice",
                            shuffledChoices.get(i));
                }
            }
        }
        updateStatus();
        timerLabel.setText("Time: " + timedSecondsRemaining + " sec");
        scoreLabel.setText("Score: " + correctCount);
        SwingUtilities.invokeLater(answerField::requestFocusInWindow);

        timedSecondsRemaining = (Integer) durationSpinner.getValue();
        updateStatus();
        timerLabel.setText("Time: " + timedSecondsRemaining + " sec");
        if (countdownTimer != null) {
            countdownTimer.stop();
        }
        countdownTimer = new Timer(1000, event -> {
            timedSecondsRemaining--;
            timerLabel.setText("Time: " + timedSecondsRemaining + " sec");
            if (timedSecondsRemaining <= 0) {
                countdownTimer.stop();
                handleTimedOut();
            }
        });
        countdownTimer.start();
    }

    private void submitTimedAnswer() {
        if (cardIndex >= deck.size() || !answerField.isEnabled()) {
            return;
        }
        if (countdownTimer != null) {
            countdownTimer.stop();
        }
        String typed = answerField.getText();
        Card card = deck.get(cardIndex);
        boolean correct = normalizeAnswer(typed).equals(normalizeAnswer(card.answer));

        answerField.setEnabled(false);
        submitButton.setEnabled(false);
        if (correct) {
            correctCount++;
            timedFeedbackLabel.setForeground(GREEN);
            timedFeedbackLabel.setText("Correct!");
        } else {
            timedFeedbackLabel.setForeground(RED);
            timedFeedbackLabel.setText("Incorrect - Correct answer: " + card.answer);
        }
        cardIndex++;
        updateStatus();
        scoreLabel.setText("Score: " + correctCount);

        feedbackTimer = new Timer(850, event -> {
            feedbackTimer.stop();
            showTimedCard();
        });
        feedbackTimer.setRepeats(false);
        feedbackTimer.start();
    }

    private void submitChoice(int choiceIndex) {
        if (cardIndex >= deck.size() ||
                choiceIndex < 0 || choiceIndex >= choiceButtons.length ||
                !choiceButtons[choiceIndex].isEnabled()) {
            return;
        }
        if (countdownTimer != null) {
            countdownTimer.stop();
        }

        Card card = deck.get(cardIndex);
        String selected = (String) choiceButtons[choiceIndex].getClientProperty("choice");
        boolean correct = normalizeAnswer(selected).equals(normalizeAnswer(card.answer));

        for (JButton button : choiceButtons) {
            button.setEnabled(false);
            Object choice = button.getClientProperty("choice");
            if (choice != null) {
                if (normalizeAnswer((String) choice).equals(normalizeAnswer(card.answer))) {
                    button.setBackground(soften(GREEN));
                } else if (button == choiceButtons[choiceIndex] && !correct) {
                    button.setBackground(soften(RED));
                }
            }
        }

        if (correct) {
            correctCount++;
            timedFeedbackLabel.setForeground(GREEN);
            timedFeedbackLabel.setText("Correct!");
        } else {
            timedFeedbackLabel.setForeground(RED);
            timedFeedbackLabel.setText("Incorrect - Correct answer: " + card.answer);
        }
        cardIndex++;
        updateStatus();
        scoreLabel.setText("Score: " + correctCount);

        feedbackTimer = new Timer(1000, event -> {
            feedbackTimer.stop();
            showTimedCard();
        });
        feedbackTimer.setRepeats(false);
        feedbackTimer.start();
    }

    private void handleTimedOut() {
        if (cardIndex >= deck.size()) {
            return;
        }

        Card card = deck.get(cardIndex);
        cardIndex++;
        updateStatus();
        answerField.setText("");
        answerField.setEnabled(false);
        submitButton.setEnabled(false);
        for (JButton button : choiceButtons) {
            button.setEnabled(false);
        }
        timedFeedbackLabel.setForeground(RED);
        timedFeedbackLabel.setText("Time's up - Correct answer: " + card.answer);

        feedbackTimer = new Timer(850, event -> {
            feedbackTimer.stop();
            showTimedCard();
        });
        feedbackTimer.setRepeats(false);
        feedbackTimer.start();
    }

    private void finishTimedQuiz() {
        stopTimers();
        int possible = deck.size();
        JOptionPane.showMessageDialog(this,
                "Quiz complete!\nFinal Score: " + correctCount + "/" + possible,
                "Timed Quiz Complete",
                JOptionPane.INFORMATION_MESSAGE);
        showPanel("timedSetup");
        resetStatus();
    }

    private void stopTimers() {
        if (countdownTimer != null) {
            countdownTimer.stop();
        }
        if (feedbackTimer != null) {
            feedbackTimer.stop();
        }
    }

    private void quitToMenu(String modeName) {
        stopTimers();
        int choice = JOptionPane.showConfirmDialog(this,
                "Quit " + modeName + " and return to the main menu?",
                "Quit " + modeName,
                JOptionPane.YES_NO_OPTION,
                JOptionPane.QUESTION_MESSAGE);
        if (choice == JOptionPane.YES_OPTION) {
            deck = new ArrayList<>();
            cardIndex = 0;
            correctCount = 0;
            answerField.setEnabled(true);
            submitButton.setEnabled(true);
            resetStatus();
            showPanel("menu");
        }
    }

    private boolean validChoice(CategoryChoice choice) {
        if (choice == null ||
                (choice.cards.isEmpty() && choice.apiCategoryId < 0)) {
            JOptionPane.showMessageDialog(this,
                    "There are no cards in this category.",
                    "Nothing to Play",
                    JOptionPane.INFORMATION_MESSAGE);
            return false;
        }
        return true;
    }

    private void updateStatus() {
        if (titleLabel.getText().equals("TIMED QUIZ")) {
            progressLabel.setText("Done " + cardIndex + " of " + deck.size());
        } else {
            progressLabel.setText("Done " + cardIndex + " of " + deck.size());
        }
        scoreLabel.setText("Score: " + correctCount);
    }

    private void resetStatus() {
        progressLabel.setText("Card 0 of 0");
        timerLabel.setText("Time: 0 sec");
        scoreLabel.setText("Score: 0");
        titleLabel.setText("TRIVIA GAME");
    }

    private void showPanel(String name) {
        ((CardLayout) content.getLayout()).show(content, name);
    }

    private static String normalizeAnswer(String answer) {
        return answer == null ? "" :
                answer.trim().replaceAll("\\s+", " ").toLowerCase(Locale.ROOT);
    }

    private static String htmlCard(String text) {
        return "<html><div style='width:520px;text-align:center'>" +
                escapeHtml(text) + "</div></html>";
    }

    private static String escapeHtml(String text) {
        return text.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;");
    }

    private List<Category> loadCategoriesFromDisk() {
        List<Category> result = new ArrayList<>();
        Path appDir = Paths.get("").toAbsolutePath();
        Path categoryDir = appDir.resolve("categories");
        List<Path> files = new ArrayList<>();

        if (Files.isDirectory(categoryDir)) {
            addTxtFiles(categoryDir, files);
        }
        addTxtFiles(appDir, files);

        files.sort((left, right) -> left.getFileName().toString()
                .compareToIgnoreCase(right.getFileName().toString()));

        for (Path file : files) {
            try {
                List<Card> cards = loadCards(file);
                if (!cards.isEmpty()) {
                    result.add(new Category(prettyName(file), cards));
                }
            } catch (IOException exception) {
                System.err.println("Could not load " + file + ": " + exception.getMessage());
            }
        }
        return result;
    }

    private static void addTxtFiles(Path directory, List<Path> files) {
        try (Stream<Path> stream = Files.list(directory)) {
            stream.filter(Files::isRegularFile)
                    .filter(path -> path.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".txt"))
                    .forEach(files::add);
        } catch (IOException exception) {
            System.err.println("Could not read " + directory + ": " + exception.getMessage());
        }
    }

    private static List<Card> loadCards(Path file) throws IOException {
        List<Card> cards = new ArrayList<>();
        for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
            line = line.trim();
            if (line.isEmpty() || line.startsWith("#")) {
                continue;
            }
            int split = line.indexOf('|');
            if (split > 0 && split < line.length() - 1) {
                cards.add(new Card(
                        line.substring(0, split).trim(),
                        line.substring(split + 1).trim()));
            }
        }
        return cards;
    }

    private static String prettyName(Path file) {
        String base = file.getFileName().toString().replaceFirst("(?i)\\.txt$", "");
        return Arrays.stream(base.split("[_\\-\\s]+"))
                .filter(word -> !word.isEmpty())
                .map(word -> Character.toUpperCase(word.charAt(0)) + word.substring(1))
                .collect(Collectors.joining(" "));
    }

    private enum Theme {
        PINK("Pink",
                new Color(93, 49, 72), new Color(204, 91, 143),
                new Color(48, 132, 91), new Color(185, 73, 99),
                new Color(255, 242, 247), new Color(255, 252, 254),
                new Color(93, 49, 72), new Color(61, 39, 51),
                new Color(135, 105, 121),
                new Color(239, 215, 226), new Color(187, 120, 47),
                new Color(246, 225, 235), new Color(230, 202, 216),
                new Color(249, 231, 239), new Color(252, 224, 237)),
        OCEAN("Ocean",
                new Color(32, 63, 83), new Color(76, 139, 173),
                new Color(50, 132, 103), new Color(190, 83, 91),
                new Color(239, 247, 250), new Color(253, 254, 255),
                new Color(32, 63, 83), new Color(34, 52, 64),
                new Color(99, 121, 136),
                new Color(215, 231, 238), new Color(190, 135, 61),
                new Color(228, 239, 244), new Color(202, 220, 229),
                new Color(235, 244, 248), new Color(220, 238, 247)),
        DARK("Dark Mode",
                new Color(19, 25, 36), new Color(171, 196, 244),
                new Color(119, 213, 163), new Color(255, 151, 164),
                new Color(25, 31, 43), new Color(37, 45, 59),
                new Color(235, 240, 250), new Color(236, 240, 247),
                new Color(174, 187, 205),
                new Color(58, 69, 87), new Color(255, 211, 137),
                new Color(40, 50, 67), new Color(66, 78, 97),
                new Color(49, 59, 75), new Color(56, 70, 91)),
        LAVENDER("Lavender",
                new Color(75, 58, 98), new Color(137, 108, 177),
                new Color(70, 133, 101), new Color(190, 91, 116),
                new Color(246, 242, 251), new Color(254, 252, 255),
                new Color(75, 58, 98), new Color(58, 49, 72),
                new Color(125, 113, 140),
                new Color(224, 215, 237), new Color(169, 116, 49),
                new Color(239, 232, 247), new Color(215, 202, 231),
                new Color(243, 237, 250), new Color(234, 222, 246)),
        FOREST("Forest",
                new Color(36, 75, 59), new Color(82, 145, 108),
                new Color(48, 132, 91), new Color(184, 77, 89),
                new Color(241, 248, 242), new Color(253, 255, 253),
                new Color(36, 75, 59), new Color(43, 61, 49),
                new Color(106, 128, 112),
                new Color(211, 228, 215), new Color(169, 118, 49),
                new Color(229, 241, 231), new Color(198, 219, 204),
                new Color(237, 246, 238), new Color(220, 238, 224)),
        SUNSET("Sunset",
                new Color(112, 67, 47), new Color(205, 119, 75),
                new Color(75, 131, 94), new Color(187, 76, 82),
                new Color(255, 246, 238), new Color(255, 253, 250),
                new Color(112, 67, 47), new Color(73, 52, 40),
                new Color(139, 112, 96),
                new Color(239, 216, 199), new Color(165, 111, 40),
                new Color(250, 234, 222), new Color(229, 198, 177),
                new Color(252, 241, 231), new Color(249, 226, 208));

        final String label;
        final Color header;
        final Color heading;
        final Color primary;
        final Color success;
        final Color danger;
        final Color background;
        final Color surface;
        final Color ink;
        final Color muted;
        final Color outline;
        final Color warning;
        final Color neutralButton;
        final Color inputBorder;
        final Color pillBackground;
        final Color selection;

        Theme(String label, Color header, Color primary, Color success,
              Color danger, Color background, Color surface, Color heading, Color ink,
              Color muted, Color outline, Color warning, Color neutralButton,
              Color inputBorder, Color pillBackground, Color selection) {
            this.label = label;
            this.header = header;
            this.heading = heading;
            this.primary = primary;
            this.success = success;
            this.danger = danger;
            this.background = background;
            this.surface = surface;
            this.ink = ink;
            this.muted = muted;
            this.outline = outline;
            this.warning = warning;
            this.neutralButton = neutralButton;
            this.inputBorder = inputBorder;
            this.pillBackground = pillBackground;
            this.selection = selection;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    private static class SurfacePanel extends JPanel {
        SurfacePanel(Color background) {
            setOpaque(false);
            setBackground(background);
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            super.paintComponent(graphics);
            Graphics2D g2 = (Graphics2D) graphics.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING,
                    RenderingHints.VALUE_ANTIALIAS_ON);
            g2.setColor(getBackground());
            g2.fillRoundRect(0, 0, getWidth(), getHeight(), 22, 22);
            g2.setColor(OUTLINE);
            g2.drawRoundRect(0, 0, getWidth() - 1, getHeight() - 1, 22, 22);
            g2.dispose();
        }
    }

    private static class RoundedButton extends JButton {
        private boolean hovered;
        private boolean pressed;

        RoundedButton(String text) {
            super(text);
            setOpaque(false);
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
            setBorder(BorderFactory.createEmptyBorder(12, 18, 12, 18));
            setCursor(java.awt.Cursor.getPredefinedCursor(java.awt.Cursor.HAND_CURSOR));
            addMouseListener(new MouseAdapter() {
                @Override
                public void mouseEntered(MouseEvent event) {
                    hovered = true;
                    repaint();
                }

                @Override
                public void mouseExited(MouseEvent event) {
                    hovered = false;
                    pressed = false;
                    repaint();
                }

                @Override
                public void mousePressed(MouseEvent event) {
                    pressed = true;
                    repaint();
                }

                @Override
                public void mouseReleased(MouseEvent event) {
                    pressed = false;
                    repaint();
                }
            });
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            Graphics2D g2 = (Graphics2D) graphics.create();
            g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING,
                    RenderingHints.VALUE_ANTIALIAS_ON);
            Color fill = getBackground();
            if (!isEnabled()) {
                fill = new Color(fill.getRed(), fill.getGreen(), fill.getBlue(), 130);
            } else if (pressed) {
                fill = shade(fill, 0.88);
            } else if (hovered) {
                fill = shade(fill, 0.95);
            }
            g2.setColor(fill);
            g2.fillRoundRect(0, 0, getWidth(), getHeight(), 14, 14);
            g2.dispose();
            super.paintComponent(graphics);
        }

        private static Color shade(Color color, double factor) {
            return new Color(
                    (int) (color.getRed() * factor),
                    (int) (color.getGreen() * factor),
                    (int) (color.getBlue() * factor));
        }
    }

    private static class LoadingIndicator extends JPanel {
        private final JLabel message = new JLabel("Loading trivia questions...");
        private final JProgressBar progress = new JProgressBar();
        private final JButton cancelButton =
                makeButton("Cancel loading", activeTheme.neutralButton);
        private Runnable cancelAction = () -> { };

        LoadingIndicator() {
            setLayout(new BoxLayout(this, BoxLayout.Y_AXIS));
            setOpaque(false);
            setAlignmentX(Component.CENTER_ALIGNMENT);

            message.setAlignmentX(Component.CENTER_ALIGNMENT);
            message.setFont(new Font("SansSerif", Font.PLAIN, 14));
            message.setForeground(MUTED);

            progress.setIndeterminate(true);
            progress.setStringPainted(false);
            progress.setBorderPainted(false);
            progress.setOpaque(true);
            progress.setBackground(activeTheme.pillBackground);
            progress.setForeground(BLUE);
            progress.setPreferredSize(new Dimension(260, 8));
            progress.setMaximumSize(new Dimension(260, 8));
            progress.setAlignmentX(Component.CENTER_ALIGNMENT);

            cancelButton.setAlignmentX(Component.CENTER_ALIGNMENT);
            cancelButton.setMaximumSize(new Dimension(180, 38));
            cancelButton.addActionListener(event -> cancelAction.run());

            add(message);
            add(Box.createVerticalStrut(8));
            add(progress);
            add(Box.createVerticalStrut(10));
            add(cancelButton);
            cancelButton.setVisible(false);
        }

        void setCancelAction(Runnable action) {
            cancelAction = action;
        }

        void setLoading(boolean loading, int questionCount) {
            message.setText(questionCount <= 0
                    ? "Loading all available questions from the trivia database..."
                    : "Loading " + questionCount +
                            " questions from the trivia database...");
            cancelButton.setVisible(loading);
            setVisible(loading);
            revalidate();
            repaint();
        }

        void setMessage(String text) {
            message.setText(text);
        }
    }

    private static class ThemeControlButton extends JButton {
        ThemeControlButton(String text) {
            super(text);
            setOpaque(false);
            setContentAreaFilled(false);
            setBorderPainted(false);
            setFocusPainted(false);
        }

        @Override
        protected void paintComponent(Graphics graphics) {
            Graphics2D g2 = (Graphics2D) graphics.create();
            g2.setColor(activeTheme.surface);
            g2.fillRect(0, 0, getWidth(), getHeight());
            g2.dispose();
            super.paintComponent(graphics);
        }
    }

    private static class Card {
        final String question;
        final String answer;
        final List<String> choices;

        Card(String question, String answer) {
            this.question = question;
            this.answer = answer;
            this.choices = new ArrayList<>();
        }

        Card(String question, String answer, List<String> choices) {
            this.question = question;
            this.answer = answer;
            this.choices = new ArrayList<>(choices);
        }
    }

    private static class Category {
        final String name;
        final List<Card> cards;

        Category(String name, List<Card> cards) {
            this.name = name;
            this.cards = cards;
        }
    }

    private static class CategoryChoice {
        final String label;
        final List<Card> cards;
        final int apiCategoryId;

        CategoryChoice(String label, List<Card> cards) {
            this.label = label;
            this.cards = cards;
            this.apiCategoryId = -1;
        }

        CategoryChoice(String label, List<Card> cards, int apiCategoryId) {
            this.label = label;
            this.cards = cards;
            this.apiCategoryId = apiCategoryId;
        }

        @Override
        public String toString() {
            return label;
        }
    }

    public static void main(String[] args) {
        SwingUtilities.invokeLater(() -> {
            try {
                UIManager.setLookAndFeel(UIManager.getSystemLookAndFeelClassName());
            } catch (Exception ignored) {
            }
            new Main().setVisible(true);
        });
    }
}
