#!/usr/bin/env groovy
/*
The following variables are currently unavailable inside a Pipeline script:
NODE_LABELS
WORKSPACE
SCM-specific variables such as SVN_REVISION
*/

// Nodes where to build
String metrics_node = 'daily_build && dsu16'
def build_node = 'tvip_tresos_base_ci'
def build_execution = ''

// Git - conti-tvip-microsar - conti-tvip-vuc
def tvip_branch = params.TVIP_BRANCH
String local_vuc_dir = 'conti-tvip-tresos'
def remote_tvip = 'buic-scm:p1/project/conti-tvip-tresos'

def remote_tvip_bin_project = params.REMOTE_TVIP_BIN_PROJECT
def tvip_bin_branch = params.TVIP_BIN_BRANCH

// Git - Forked projects
def fork = false   // If true, project is send to forks

// Metrics
def warnings_only = 'false'
def build_user = 'uidg4627'
String jenkins_base_log_path = util.jenkins_base_log_path

/* Composed */
def baseline_name
def workarea
def previous_baseline = "${params.PREVIOUS_BASELINE}" ? "${params.PREVIOUS_BASELINE}" : ' '

/* Do not trigger automatic build when change merged for new TVIP-VUC Baseline */
boolean event = "${params.GERRIT_EVENT_TYPE}" == 'change-merged'
boolean subject = "${params.GERRIT_CHANGE_SUBJECT}" =~ /\W*((?i)integrate tvip-vuc(?-i))\W*/

if (event && subject) {
    print "${params.GERRIT_CHANGE_SUBJECT}: change merged to build new baseline"
    currentBuild.result = 'SUCCESS'
    return
}

def scope_map = [
     'tresos':     ['internal': 'tvip_eb', 'public': 'tvip_tresos'],
]

release_id = scope_map["${params.BUILD_CONFIG}"]["${params.SCOPE}"]
def save_package_to
workarea = 'package\\conti\\conti-tvip-eb'

/* Set environment for all notes */
def envList = [
/* From environment */
    'BUILD_LOG_URL=' + env.BUILD_URL,
    'BUILD_NUMBER=' + env.BUILD_NUMBER,
    'JENKINS_HOME=' + env.JENKINS_HOME,
    'JOB_BASE_NAME=' + env.JOB_BASE_NAME,
    'JOB_NAME=' + env.JOB_NAME,
/* From build parameters */
    'BUILD_CONFIG=' + params.BUILD_CONFIG,
    'BUILD_NOTES=' + params.BUILD_NOTES,
    'CAS_BRANCH=' + params.CAS_BRANCH,
    'SCOPE=' + params.SCOPE,
    'SEND_TO=' + params.SEND_TO,
    'TRIGGER_VARIANTS=' + params.TRIGGER_VARIANTS,
/* From gerrit trigger*/
/* From script */
    'PREVIOUS_BASELINE=' + previous_baseline,
    'RELEASE_ID=' + release_id,
    'SAVE_PACKAGE_TO=' + save_package_to,
]
/* Check for public parameters */
if (params.SCOPE == 'public') {
    fork = true
    if (!"${params.BUILD_CONFIG}".contains('tresos') && previous_baseline == ' ') {
        error 'Public scope requires previous baselines as arguments'
    }
    if ("${params.NEW_VERSION}" == '' || "${params.NEW_VERSION}" == '-') {
        error 'New version argument is required'
    }
}
/*
*   stream_map:
*       splitted by nodes, probably one day everithing will be done on the same
*       machine avoiding the uso of multi-purposes build for a single objective
*/
def tresos_releases  = ['tvip_tresos', 'tvip_eb']
def stream_map = [
        (build_node):
        [
                'Bootstrap' : tresos_releases,
                'Untracked' : tresos_releases,
                'Build'     : tresos_releases,
                'Tickets'   : tresos_releases,
                'Deliver'   : tresos_releases,
                'Notify'    : tresos_releases,
        ]
]
def build_stages = stream_map[build_node]

/* Main Execution */
node(build_node)
        {
        /***********************************************/
        stage_name = 'Bootstrap'
        /***********************************************/
    if (build_stages[stage_name].contains(release_id)) {
        stage('Bootstrap')
        {
            /* WORKSPACE needs to be calculated for each node execution */
            workspace = util.getWorkspace()
            save_package_to = "$workspace\\Releases\\${release_id}"
            // Download telematics-cm
            util.dowloadTelematicsCM("$workspace/telematics-cm")
            checkout_to = "${workspace}\\telematics-cm"
            envList = util.updateList("WORKSPACE=${workspace}", envList)
            envList = util.updateList("SAVE_PACKAGE_TO=$save_package_to", envList)
            envList = util.updateList("BUILD_FILES_URL=${workspace}", envList)

            try {
                git_cleanup_script = "${checkout_to}\\windows\\bootstrap_tresos.bat"
                bat("IF EXIST ${git_cleanup_script} ${git_cleanup_script} ${workspace}")
                bat('bash -c \"repo forall -c git clean -df && repo forall -c git reset --hard\"')
                bat("bash -c 'repo init -u ${remote_tvip}/manifest -b ${tvip_branch}'")
                bat('bash -c \"repo sync --force-sync --force-broken --quiet\"')
                bat('bash -c \"repo manifest -r  > build_manifest.xml\"')
                // change tresos links permisions
                bat('bash -c \"chmod 666 EB_tresos/links/*.link\"')
                if (params.SCOPE == 'internal') {
                    baseline_name = "TVIP_IMXEB_XL_3.y_JENKINS_${env.BUILD_NUMBER}"
                } else {
                    baseline_name = "${params.NEW_VERSION}"
                }
                print "previous_baseline = \"${previous_baseline}\""
                if (previous_baseline == ' ' || previous_baseline == '-') {
                    bat("${workspace}\\telematics-cm\\windows\\get_tresos_previous_baseline.bat")
                    previous_baseline = readFile("${workspace}/previous_baseline.log")
                    previous_baseline = previous_baseline.trim()
                    print "previous_baseline = ${previous_baseline}"
                    bat("del ${workspace}\\previous_baseline.log")
                }
            } catch (err) {
                echo err.toString()
                envList.add('BUILD_STATUS=failed')
                currentBuild.result = 'FAILURE'
            } finally {
                stage_location = "\\\\dpfs01p1\\didt6639\\TELEMATICS_PLATFORM\\Jenkins\\Documents\\${release_id}\\${baseline_name}"
                envList = util.updateList("BASELINE_NAME=${baseline_name}", envList)
                envList = util.updateList("PREVIOUS_BASELINE=${previous_baseline}", envList)
            }
        }
    }
    /***********************************************/

    try {
        /***********************************************/
        stage_name = 'Build'
        /***********************************************/
        if (currentBuild.result != 'FAILURE' && build_stages[stage_name].contains(release_id)) {
            stage("${stage_name}")
            {
                withEnv(envList)
                {
                    bat("bash -c \"./tools/repo/tickets_bash_for_windows --quiet ${env.PREVIOUS_BASELINE}\"")
                    bat("IF NOT EXIST ${stage_location} MKDIR ${stage_location}")
                    // Delete previous error exections
                    bat("IF EXIST ${stage_location}\\${workarea} RD /S/Q ${stage_location}\\${workarea}")
                    bat("IF EXIST ${workspace}\\change-log.txt COPY ${workspace}\\change-log.txt \
${stage_location}\\change-log.txt")
                    bat("IF EXIST ${workspace}\\change-summary.txt COPY ${workspace}\\change-summary.txt \
${stage_location}\\change-summary.txt")
                    bat("IF EXIST ${workspace}\\build_manifest.xml COPY ${workspace}\\build_manifest.xml \
${stage_location}\\build_manifest.xml")
                    bat("IF EXIST ${stage_location}\\change-log.txt \
python3 ${checkout_to}\\git_merge_tracker_generator.py ${stage_location}\\change-log.txt ${env.BASELINE_NAME} \
${env.RELEASE_ID} ${env.PREVIOUS_BASELINE}")
                    try {
                        build_execution = "python3 ${checkout_to}\\build_tvip_tresos.py ${env.WORKSPACE} \
${env.RELEASE_ID} ${env.JOB_BASE_NAME} ${env.BASELINE_NAME} \"${env.SAVE_PACKAGE_TO}\""
                        bat(build_execution)
                        bat("bash -c \"telematics-cm/linux/tvip/push_tresos_manifest.sh `pwd` ${env.BASELINE_NAME} \
${env.PREVIOUS_BASELINE} ${tvip_branch} ${env.SCOPE}\"")
                    }
                    catch (err) {
                        // Copy ERR files in case of failure
                        echo err.toString()
                        bat("ROBOCOPY ${workspace} ${stage_location} *.err /NP /NDL /S /MIN:1")
                        error 'Failed while building platform'
                        envList.add('BUILD_STATUS=failed')
                        currentBuild.result = 'FAILURE'
                    }
                    finally {
                        bat("IF EXIST ${workspace}\\execute.log COPY ${workspace}\\execute.log \
${stage_location}\\${env.BASELINE_NAME}_build.log")
                        bat("IF EXIST ${workspace}\\Metrics.log COPY ${workspace}\\Metrics.log \
${stage_location}\\Metrics.log")
                    }
                } // withEnv
            } /* stage */
        } /* check stage */

        /***********************************************/
        stage_name = 'Untracked'
        /***********************************************/
        if (build_stages[stage_name].contains(release_id)) {
            stage("${stage_name}")
            {
                withEnv(envList)
                        {
                            bat('bash -c "repo forall -c git ls-files --others --exclude-standard > untracked_files"')
                            bat('for %%a in (\"untracked_files\") do if %%~za GTR 0 (ECHO WARNING: \
UNTRACKED FILES PRESENT & TYPE untracked_files & EXIT 0)')
                        } /* withEnv */
            } /* stage */
        }
    } catch (err) {
        echo err.toString()
        currentBuild.result = 'FAILURE'
        envList = util.updateList("BUILD_NOTES=Failed_on_${stage_name}", envList)
    } finally {
        currentBuild.description = "${baseline_name}"
        parsing_rule = "${workspace}\\telematics-cm\\config\\parsing\\bolero"
        step([$class: 'LogParserPublisher', failBuildOnError: true, projectRulePath: parsing_rule,\
 unstableOnWarning: true, useProjectRule: true])
    } /* finally */
}  /* node */

node(metrics_node)
{
    /* WORKSPACE needs to be calculated for each node execution */
    workspace = util.getWorkspace()
    envList = util.updateList("WORKSPACE=${workspace}", envList)

    // Download telematics-cm
    util.dowloadTelematicsCM("$workspace/.launchers")

    // Update acoording to last steps
    build_status = (currentBuild.result == 'FAILURE') ? 'failed' : 'success'
    envList.add('BUILD_STATUS=' + build_status)

    /***********************************************/
    stage_name = 'Tickets'
    /***********************************************/
    if (build_stages[stage_name].contains(release_id)) {
        stage("${stage_name}")
        {
            withEnv(envList) {
                stage_location = "/u01/app/jenkins/documents/${env.RELEASE_ID}/${env.BASELINE_NAME}"
                // Copy the log_content generated by the console parser
                node('tp_buic-jenkins-dpk-1') {
                    jobSubDir = 'TVIP'
                    def jenkins_log_path = "${jenkins_base_log_path}/jobs/Telematics/jobs/${jobSubDir}/jobs/" +
                            "${env.JOB_BASE_NAME}/builds/${env.BUILD_NUMBER}"
                    try {
                        sh("rsync -av ${jenkins_log_path}/log_content.html \
${build_user}@${metrics_node}:${stage_location}")
                    }
                    catch (err) {
                        echo err.toString()
                        echo 'WARNING: retrieval of log_content failed, check the host authentication string'
                    }
                } /* node */
                def packages = "${baseline_name}_build.log Metrics.log log_content"
                def log_directories = "${stage_location}"
                sh("python3 ${workspace}/.launchers/warnings_finder.py ${log_directories} ${stage_location} \
${warnings_only} \"${packages}\"")
                if ((params.SCOPE == 'public')) {
                    node(build_node) {
                        workspace = util.getWorkspace()
                        bat("python3 ${workspace}/telematics-cm/jira_update_integrated.py ${env.RELEASE_ID} \
${env.BASELINE_NAME}")
                    }
                } /* if public*/
            } /* withEnv */
        } /* stage */
    }

    /***********************************************/
    stage_name = 'Deliver'
    /***********************************************/
    if (build_stages[stage_name].contains(release_id)) {
        stage("${stage_name}")
        {
            workspace = util.getWorkspace()
            if (fork) {
                withEnv(envList)
                {
                    //tvip_tresos push M4 binaries
                    try {
                        sh("rm ${workspace}/*.7z")
                    }
                    catch (err) {
                        print('Nothing to remove')
                    }
                    sh("cp -v /u01/app/jenkins/releases/TVIP/${release_id}/${env.BASELINE_NAME}/${env.BASELINE_NAME}.7z\
 ${workspace}")
                    sh("bash ${workspace}/.launchers/linux/tvip/push_appl_binary.sh ${workspace} ${local_vuc_dir} \
${remote_tvip_bin_project} ${tvip_bin_branch} ${tvip_branch}")
                } //withEnv
            } else {
                echo 'Project not synched'
            }
        } /* stage */
    }
    /***********************************************/
    stage('Notify')
    /***********************************************/
    {
        withEnv(envList)
        {
            sh("""python3 ${workspace}/.launchers/build_email_generator.py ${env.RELEASE_ID} \
${env.BASELINE_NAME} ${env.BUILD_LOG_URL} ${env.workspace} '${env.BUILD_NOTES}' '${env.SEND_TO}' ${env.BUILD_STATUS}""")
        }
    } /* stage */
    /* Run parser */
    parsing_rule = "${checkout_to}/config/parsing/elektrobit"
    step([$class: 'LogParserPublisher', failBuildOnError: true, projectRulePath: parsing_rule, \
              unstableOnWarning: true, useProjectRule: true])
} /* node */
/* End Main Execution */

