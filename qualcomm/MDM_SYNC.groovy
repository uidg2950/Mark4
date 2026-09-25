try{
    node('mdm_sync'){
        timeout(time: 8, unit: 'HOURS') {
            stage('init'){
                 build('MDM_SYNC_INIT')
            }

            stage('mdm9x15'){
                build('MDM9615-LE-5-5-1_AMSS_DEVICE')
                build('MDM9615-LE-5-5-1_AMSS_OEM')
            }

            stage('mdm9x28'){
                build('MDM9607-LE-2-0-1_AMSS_STANDARD_OEM')
                build('MDM9607-LE-2-0-1_TEST_DEVICE')
            }

            stage('mdm9x50'){
                build('MDM9650-LE-2-3_AMSS_STANDARD_OEM')
                build('MDM9650-LE-2-3_TEST_DEVICE')
            }

            stage('sa415m'){
                build('SA415M-LE-1-7_AMSS_STANDARD_OEM')
                build('SA415M-LE-1-7_TEST_DEVICE')
                build('SA415M-LE-1-7_AMSS_STANDARD_OEM_IMX')
            }

            stage('sa515m'){
                build('SA515M-LE-2-0_AMSS_STANDARD_OEM')
                build('SA515M-LE-2-0_TEST_DEVICE')
                build('SA515M-LE-2-0_AMSS_STANDARD_OEM_EAP')

                build('SA515M-LE-2-1_AMSS_STANDARD_OEM')
                build('SA515M-LE-2-1_TEST_DEVICE')
                build('SA515M-LE-2-1_AMSS_STANDARD_OEM_EAP')
            }

            stage('misc'){
                build("QUD-WIN-1-1_QTI-TOOLS_DEVICE_SOURCE")
            }

            stage('report'){
                build('MDM_SYNC_REPORT')
            }
        }
    }
} catch (err) {
    echo err.toString()
    currentBuild.result = 'FAILURE'
    mail bcc: '', body: "Check your jobs! \n${JOB_NAME}-${BUILD_NUMBER}\n${BUILD_URL}", cc: '', from: '', replyTo: '', subject: 'Build for MDM_SYNC failed', to: '07WWMGTPINT@conti.de'
}
