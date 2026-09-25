#!/usr/bin/env groovy
/*
The following variables are currently unavailable inside a Pipeline script:

NODE_LABELS
WORKSPACE
SCM-specific variables such as SVN_REVISION
*/

// G. Variables
def workspace                                           // This will defined in the node context
def parsing_rule
def checkout_to
def clone_timeout_minutes = 20
def cleanup_ws = true
String properties_file = "${env.JOB_BASE_NAME}.properties"

// Nodes
def build_node = 'conmod_baseline_build && dsu16 && conmod'
String metrics_node = util.metrics_node
def windows_node = 'release_plan'
def packing_node = 'dsu16'

// Git - telematics-cm & conmod-cm
def conmod_cm_branch = 'master'
def telematics_cm_branch = 'conmod-cm'
def conmod_cm_repo = 'buic-scm:p1/project/common/conmod-cm.git'
def telematics_cm_repo = 'buic-scm:p1/project/common/telematics-cm.git'

// Environment
String stash_name = 'build-properties'

/* Set environment for all notes */
def env_list = [
/* From environment */
    'BUILD_LOG_URL=' + env.BUILD_URL,
    'BUILD_NUMBER=' + env.BUILD_NUMBER,
    'JOB_BASE_NAME=' + env.JOB_BASE_NAME,
    'JOB_NAME=' + env.JOB_NAME,
/* From build parameters */
    'PROJECT=' + params.PROJECT,
    'CAS_TARGET_HW=' + params.CAS_TARGET_HW,
    'BASE_VERSION=' + params.BASE_VERSION,
    'RELEASE_ID=' + params.RELEASE_ID,
    'OB_REF=' +params.OLDER_BASELINE_REFERENCE,
    'NB_REF=' +params.NEWER_BASELINE_REFERENCE,
    'LABEL=' +params.LABEL,
    'FIX_VERSION=' +params.FIX_VERSION
/* From gerrit trigger*/
/* From script */
]

/* Main Execution */
node(build_node) {
    workspace = util.getWorkspace()
    parsing_rule = "${checkout_to}/config/parsing/sdk"
    checkout_to = "${WORKSPACE}/.launchers"
    checkout_to_conmod = "${checkout_to}/conmod-cm"
    nb_ref = FIX_VERSION == "-" ? NEWER_BASELINE_REFERENCE :  FIX_VERSION

    deleteDir()   /* Cleaning for Next Execution */
    env_list.add('WORKSPACE=' + workspace)

    try {
        timestamps {
            stage('Environment'){
                sh("echo 'Environment'")
                checkout([$class: 'GitSCM', branches: [[name: telematics_cm_branch ]],
                userRemoteConfigs: [[url: telematics_cm_repo]],
                extensions: [[$class: 'RelativeTargetDirectory',
                relativeTargetDir: "${checkout_to}"]]])
                // nesting conmod-cm
                checkout([$class: 'GitSCM', branches: [[name: conmod_cm_branch ]],
                userRemoteConfigs: [[url: conmod_cm_repo]],
                extensions: [[$class: 'RelativeTargetDirectory',
                relativeTargetDir: "${checkout_to_conmod}"]]])
                }
            stage('change_logs'){
                withEnv(env_list){
                        sh("bash ${checkout_to_conmod}/change_logs_generator.sh '${WORKSPACE}' '${PROJECT}' '${CAS_TARGET_HW}' '${BASE_VERSION}' '${RELEASE_ID}' '${NB_REF}' '${OB_REF}'")
                        util.saveEnvironment(workspace, properties_file, stash_name)
                    }
                }
            stage('re-formatting logs'){
                withEnv(env_list){
                        sh("python3 ${checkout_to_conmod}/change_report_cvs_format.py '${WORKSPACE}' '${NB_REF}' '${OB_REF}'")
                        util.saveEnvironment(workspace, properties_file, stash_name)
                    }
                }
            if (params.LABEL != '-'){
                stage('labeling_tickets') {
                    withEnv(env_list){
                            sh("python3 ${checkout_to}/tickets_lables_updater.py '${WORKSPACE}' '${OB_REF}' '${NB_REF}' '${LABEL}' '${FIX_VERSION}'")
                            util.saveEnvironment(workspace, properties_file, stash_name)
                        }
                    }
                }
            }
    } catch (err) {
        currentBuild.result = 'FAILURE'
        cleanup_ws = false
    } finally {
        currentBuild.description = "${nb_ref}"

        if (cleanup_ws) {
            deleteDir()   /* Cleaning for Next Execution */
        }
    } /* finally */
} /* node */
/* End Main Execution */
