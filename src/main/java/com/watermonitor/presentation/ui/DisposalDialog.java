package com.watermonitor.presentation.ui;

import com.watermonitor.common.model.DisposalRecord;

import javax.swing.JButton;
import javax.swing.JDialog;
import javax.swing.JLabel;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;
import javax.swing.JTextField;
import javax.swing.SwingUtilities;
import java.awt.BorderLayout;
import java.awt.Component;
import java.awt.FlowLayout;
import java.awt.GridBagConstraints;
import java.awt.GridBagLayout;
import java.awt.Insets;
import java.awt.Window;
import java.time.LocalDateTime;
import java.util.UUID;

/**
 * 告警处置登记对话框。
 *
 * <p>只有“已确认”的告警才能打开；确认后填写处置人、措施、结论，
 * 返回 {@link DisposalRecord}，由 {@code AlarmEngine.dispose} 完成状态流转。</p>
 */
@SuppressWarnings("serial")
public final class DisposalDialog extends JDialog {

    private final String alertId;
    private final JTextField personField = new JTextField(16);
    private final JTextArea measuresArea = new JTextArea(3, 28);
    private final JTextArea conclusionArea = new JTextArea(3, 28);
    private DisposalRecord result;

    private DisposalDialog(Window owner, String alertId) {
        super(owner, "告警处置", ModalityType.APPLICATION_MODAL);
        this.alertId = alertId;

        setLayout(new BorderLayout(6, 6));
        add(buildForm(), BorderLayout.NORTH);
        add(buildButtons(), BorderLayout.SOUTH);
        pack();
        setLocationRelativeTo(owner);
        setResizable(false);
    }

    /**
     * 打开模态对话框并返回处置记录。
     *
     * @return 用户确认后的处置记录；取消返回 {@code null}
     */
    public static DisposalRecord showDialog(Component parent, String alertId) {
        Window owner = parent == null ? null : SwingUtilities.getWindowAncestor(parent);
        DisposalDialog dialog = new DisposalDialog(owner, alertId);
        dialog.setVisible(true);
        return dialog.result;
    }

    private JPanel buildForm() {
        JPanel form = new JPanel(new GridBagLayout());
        GridBagConstraints c = new GridBagConstraints();
        c.insets = new Insets(4, 4, 4, 4);
        c.anchor = GridBagConstraints.WEST;
        c.fill = GridBagConstraints.HORIZONTAL;

        c.gridx = 0;
        c.gridy = 0;
        form.add(new JLabel("处置人"), c);
        c.gridx = 1;
        form.add(personField, c);

        c.gridx = 0;
        c.gridy = 1;
        form.add(new JLabel("处置措施"), c);
        c.gridx = 1;
        form.add(new JScrollPane(measuresArea), c);

        c.gridx = 0;
        c.gridy = 2;
        form.add(new JLabel("处置结论"), c);
        c.gridx = 1;
        form.add(new JScrollPane(conclusionArea), c);
        return form;
    }

    private JPanel buildButtons() {
        JPanel buttons = new JPanel(new FlowLayout(FlowLayout.RIGHT));
        JButton ok = new JButton("确定");
        JButton cancel = new JButton("取消");
        ok.addActionListener(event -> onOk());
        cancel.addActionListener(event -> dispose());
        buttons.add(ok);
        buttons.add(cancel);
        return buttons;
    }

    private void onOk() {
        String person = personField.getText().trim();
        String measures = measuresArea.getText().trim();
        String conclusion = conclusionArea.getText().trim();
        if (person.isEmpty() || measures.isEmpty() || conclusion.isEmpty()) {
            JOptionPane.showMessageDialog(this, "处置人、处置措施、处置结论都不能为空",
                    "提示", JOptionPane.WARNING_MESSAGE);
            return;
        }

        result = new DisposalRecord(
                "DIS-" + UUID.randomUUID().toString().replace("-", "").substring(0, 8),
                alertId,
                person,
                measures,
                conclusion,
                LocalDateTime.now());
        dispose();
    }
}
