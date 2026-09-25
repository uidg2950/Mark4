#!/usr/bin/env groovy
/*
The following variables are currently unavailable inside a Pipeline script:

NODE_LABELS
WORKSPACE
SCM-specific variables such as SVN_REVISION
*/
String properties_file = "${env.JOB_BASE_NAME}.properties"
String metrics_node = 'monitor_changes'

// Git - telematics-cm
def devel_branch = (params.DEVEL_BRANCH)? params.DEVEL_BRANCH:'jenkins_working'
def remote = 'buic-scm:p1/project/common/telematics-cm'
def credentials = 'f5612192-0817-422a-a13f-db929e0bd784'

// metrics_node
def incremental = params.GERRIT_CHANGE_SUBJECT != null
def stash_name = 'build-properties'
def gerrit_change_subject = params.GERRIT_CHANGE_SUBJECT

/* Set environment for all notes */
def env_list = [
    /* From environment */
    "BASELINE_NAME=${env.BUILD_TAG}",
    "JOB_BASE_NAME=${env.JOB_BASE_NAME}",
    /* From build parameters */
    "BASE_VERSION=${params.BASE_VERSION}",
    "CAS_TARGET_HW=${params.CAS_TARGET_HW}",
    "PREVIOUS_BASELINE=${params.PREVIOUS_BASELINE}",
    "PROJECT=${params.PROJECT}",
    "RELEASE_ID=${params.RELEASE_ID}",
    "SEND_TO=${params.SEND_TO}",
    /* From gerrit trigger*/
    "GERRIT_BRANCH=${params.GERRIT_BRANCH}",
    "GERRIT_CHANGE_ID=${params.GERRIT_CHANGE_ID}",
    "GERRIT_CHANGE_NUMBER=${params.GERRIT_CHANGE_NUMBER}",
    "GERRIT_CHANGE_OWNER_EMAIL=${params.GERRIT_CHANGE_OWNER_EMAIL}",
    "GERRIT_CHANGE_SUBJECT=${params.GERRIT_CHANGE_SUBJECT}",
    "GERRIT_CHANGE_URL=${params.GERRIT_CHANGE_URL}",
    "GERRIT_PATCHSET_NUMBER=${params.GERRIT_PATCHSET_NUMBER}",
    "GERRIT_PATCHSET_REVISION=${params.GERRIT_PATCHSET_REVISION}",
    "GERRIT_PATCHSET_UPLOADER_EMAIL=${params.GERRIT_PATCHSET_UPLOADER_EMAIL}",
    "GERRIT_PROJECT=${params.GERRIT_PROJECT}",
    "GERRIT_REFSPEC=${params.GERRIT_REFSPEC}"
]

node(metrics_node) {
    try{
        /* WORKSPACE needs to be calculated for each node execution */
        workspace = util.get_workspace()
        env_list = update_list("WORKSPACE=${workspace}", env_list)
        checkout([$class: 'GitSCM', branches: [[name: "${devel_branch}"]], userRemoteConfigs: [[url: "${remote}", credentialsId: "${credentials}"]], extensions: [[$class: 'RelativeTargetDirectory', relativeTargetDir: "${workspace}/.launchers"]]])


        if(env.JOB_BASE_NAME =~ /MERGED/ )
        {
            /***********************************************/
            stage_name = 'Star Wars'
            /***********************************************/
            stage("${stage_name}")
            {
                dir('/u01/app/jenkins/documents/starwars')
                {
                    deleteDir()
                    git 'https://github.com/alexmiguel/Star-Wars-Intro.git'
                    // Aply patch
                    sh 'curl http://dpvx014x.auto.contiwan.com/scripts/starwars/telematics.patch | patch -p 1' // TODO: Mustang replacement!!!
                }
            } /* stage */
        }

        /***********************************************/
        stage_name = 'Confluence'
        /***********************************************/
        stage("${stage_name}")
        {
            withEnv(env_list)
            {
                if (incremental) {
                    /* There are two modalities for this: Monthly and Weekly */
                    if(env.JOB_BASE_NAME =~ /MERGED/ ) {
                        sh("""python3 ${workspace}/.launchers/confluence_change_merged_cw_report.py ${env.GERRIT_PROJECT} ${env.GERRIT_CHANGE_NUMBER} ${env.GERRIT_CHANGE_URL} ${env.GERRIT_CHANGE_OWNER_EMAIL} ${env.GERRIT_PATCHSET_UPLOADER_EMAIL}""")
                    } else {
                        sh("""python3 ${workspace}/.launchers/confluence_change_merged_report.py ${env.RELEASE_ID} ${env.GERRIT_PROJECT} ${env.GERRIT_CHANGE_NUMBER} ${env.GERRIT_CHANGE_URL} ${env.GERRIT_CHANGE_OWNER_EMAIL} ${env.GERRIT_PATCHSET_UPLOADER_EMAIL}""")
                    }
                } else
                {
                    if (env.JOB_BASE_NAME =~ /MERGED/) {
                        sh("""python3 ${workspace}/.launchers/confluence_change_merged_cw_report.py ${env.RELEASE_ID}""")
                    } else {
                        sh("""python3 ${workspace}/.launchers/confluence_change_merged_report.py ${env.RELEASE_ID}""")
                    }

                }
            } /* withEnv */
        } /* stage */
    } catch (err) {
        echo err.toString()
        currentBuild.result = 'FAILURE'
        mail bcc: '', body: "Check your jobs at: ${BUILD_URL}", cc: '', from: '', replyTo: '', subject: "Job ${JOB_BASE_NAME} has just failed!", to: '07WWMGTPINT@conti.de,au_zu_mg_tp_ci_support@continental.com'
    }
}

def update_list(String element, List env_list)
{
    // Scripts not permitted to use method java.util.List set
    // Scripts not permitted to use DefaultGroovyMethods each | eachWithIndex
    env_list_clone = []

    def found = false
    def element_key = element.tokenize('=').getAt(0)
    def element_value = element.tokenize('=').getAt(1)

    for (env in env_list)
    {
        def env_key = env.tokenize('=').getAt(0)
        String env_value = env.tokenize('=').getAt(1)

        if (!found && element_key == env_key ) {
            found = true
            if(element_value != env_value) {
                print "INFO: overwriting list element ${env_key}"
                echo "'${env_value}' --> '${element_value}'"
                env_value = element_value
                // Scripts not permitted to use method java.util.Map remove
                //  properties_map.remove(element_key)
            }
        }
        env_list_clone.add("${env_key}=${env_value}")
    } /* for */

    if (!found)
    {
        echo "Add new element ${element}"
        env_list_clone.add(element)
    } /* if not updated  */

    echo env_list_clone.toString()
    return env_list_clone
} /* update_list */
