/*
 * To change this license header, choose License Headers in Project Properties.
 * To change this template file, choose Tools | Templates
 * and open the template in the editor.
 */
package fimalibuseradmin;

import javax.swing.*;
import java.awt.event.ActionListener;
import java.awt.event.WindowListener;
import java.awt.Dimension;
import java.awt.Toolkit;
import java.awt.event.ActionEvent;
import java.awt.event.WindowEvent;

/**
 * This class implements a simple gui interface to manage FiMaLibDB users.
 * This can be run from the command line when installing a FiMaLibDB instance
 * 
 * @author Peter Werno
 */
public class FiMaLibUserAdmin extends JFrame implements ActionListener, WindowListener {
    boolean needsSaving = false;
    
    JMenuBar menu;
    JMenu userMenu;
    
    JMenuItem userAddMenu;
    JMenuItem groupAddMenu;
    JMenuItem prefMenu;
    JMenuItem quitMenu;
    
    JMenu editMenu;
    
    JMenuItem editInsert;
    JMenuItem editUpdate;
    JMenuItem editDelete;
    
    public FiMaLibUserAdmin() {
        super();
    }
    
    private void quitApplication() {
        if(this.needsSaving) {
            int result = JOptionPane.showConfirmDialog(this, "Do you want to save unsave changes?", "Quit Application",
                JOptionPane.YES_NO_CANCEL_OPTION,
                JOptionPane.QUESTION_MESSAGE);
            
            if(result == JOptionPane.YES_OPTION){
                // TODO: Implement saving
                System.exit(0);
            }
            else if (result == JOptionPane.NO_OPTION){
                System.exit(0);
            }
            
            return;
        }
        
        System.exit(0);
    }
    
    public void initialize() {
        Dimension screenSize = Toolkit.getDefaultToolkit().getScreenSize();
        double width = screenSize.getWidth();
        double height = screenSize.getHeight();
  
        this.setDefaultCloseOperation(JFrame.DO_NOTHING_ON_CLOSE);
        this.addWindowListener(this);
        
        menu = new JMenuBar();
        
        userMenu = new JMenu("User");
        
        userAddMenu = new JMenuItem("New User");
        userAddMenu.addActionListener(this);
        groupAddMenu = new JMenuItem("New Group");
        groupAddMenu.addActionListener(this);
        prefMenu = new JMenuItem("Preferences");
        prefMenu.addActionListener(this);
        quitMenu = new JMenuItem("Quit");
        quitMenu.addActionListener(this);
        
        userMenu.add(userAddMenu);
        userMenu.add(groupAddMenu);
        userMenu.add(new JSeparator());
        userMenu.add(prefMenu);
        userMenu.add(new JSeparator());
        userMenu.add(quitMenu);
        
        menu.add(userMenu);
        
        editMenu = new JMenu("Edit");
        
        editInsert = new JMenuItem("Insert");
        editInsert.addActionListener(this);
        editUpdate = new JMenuItem("Update");
        editUpdate.addActionListener(this);
        editDelete = new JMenuItem("Delete");
        editDelete.addActionListener(this);
        
        editMenu.add(editInsert);
        editMenu.add(editUpdate);
        editMenu.add(editDelete);
        
        menu.add(editMenu);
        
        this.setJMenuBar(menu);
        
        this.setSize((int)(width * 0.8), (int)(height * 0.8));
        this.setLayout(null);
        this.setVisible(true);
    }

    @Override
    public void actionPerformed(ActionEvent e) {
        Object source = e.getSource();
        
        if(source == this.userAddMenu) {
            this.needsSaving = true;
        }
        else if(source == this.quitMenu) {
            quitApplication();
        }
    }

    @Override
    public void windowOpened(WindowEvent e) {
    }

    @Override
    public void windowClosing(WindowEvent e) {
        quitApplication();
    }

    @Override
    public void windowClosed(WindowEvent e) {
    }

    @Override
    public void windowIconified(WindowEvent e) {
    }

    @Override
    public void windowDeiconified(WindowEvent e) {
    }

    @Override
    public void windowActivated(WindowEvent e) {
    }

    @Override
    public void windowDeactivated(WindowEvent e) {
    }
    
    /**
     * @param args the command line arguments
     */
    public static void main(String[] args) {
        System.setProperty("apple.eawt.quitStrategy", "CLOSE_ALL_WINDOWS");
        
        FiMaLibUserAdmin fmlua = new FiMaLibUserAdmin();
        fmlua.initialize();
    }
}
