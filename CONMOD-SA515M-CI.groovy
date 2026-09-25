#!/usr/bin/env groovy
/******************************************************************************
*
*  (c) 2017-2024 Continental Automotive Systems, Inc., all rights reserved
*
*  All material contained herein is CONTINENTAL CONFIDENTIAL and PROPRIETARY.
*  Any reproduction of this material without written consent from
*  Continental Automotive Systems, Inc. is strictly forbidden.
*
*  Filename:  HTP-APP-CI.groovy
*
*  Description: CI build validations for telematics linux
*
*******************************************************************************/
@Library('pipeline-global-library')
import org.continental.workflow.pipeline.UnitTestReportManager

// Gobals

// Where to build

def build_node = 'conmod_ci_build && dsu16 && conmod'
String metrics_node = util.metrics_node

def release_id_framework = 'otp-framework-2.y' //??
def base_version_framework = 'framework-2.y' //??

// Git - telematics-cm
def devel_branch = (params.DEVEL_BRANCH) ? params.DEVEL_BRANCH : 'conmod-cm'
def remote = 'buic-scm:p1/project/common/telematics-cm'
def credentials = 'f5612192-0817-422a-a13f-db929e0bd784'

// Constants
String default_recipents = '07_WW_MG_TP_INT,07_ww_mg_tp_automata,jacob.palacios'

// Metrics
def build_status = 'success'
def build_timeout_minutes = 300
def depends_on = ''
def framework_compilation_status = 'success'
def gerrit_patchset_status = ''
def google_test_build = '0'
def kw_build = '0'
def kw_issues = '-1'
def repo_download_type = 'cherry-pick' // default behavior, it can overwriten at run-time
def otp_host_version = null
def otp_toolchain_version = null
def cas_rwfs = ''
def ret_make = '2'
def ret_make_image = ret_make
def send_to = (params.SEND_TO) ? params.SEND_TO : default_recipents
def set_verdict = true
String stash_name = 'build-properties'
def untracked_files = '0'

String build_clobber = 'false'
String framework_compilation_enabled = 'false'
String google_test_enabled = 'false'

// Testing
def test_type = 'Smoke'

// Domains: APP, NAD, NADIF
String APP_domain = 'APP' //??
String NAD_domain = 'NAD' //??
String SYS_domain = 'SYS'
String PKG_domain = 'PKG'

// Declare particular values to extend domains used for testing, otherwise APP will be used
List domains = [APP_domain, NAD_domain]  //??
List targeted_ci_domains = []

Map test_domains_map = [
    'otp-sa515m-thick-3.y':           targeted_ci_domains,
    'conmod-sa515m-3.y':              targeted_ci_domains,
    'conmod-sa515m-cl43-3.y':         targeted_ci_domains,
    'conmod-sa515m-cl46-3.y':         targeted_ci_domains,
    'conmod-sa515m-cl46r3-3.y':       targeted_ci_domains,
    'conmod-sa515m-cl8r1-3.y':        targeted_ci_domains,
    'conmod-sa515m-cl8r12-3.y':       targeted_ci_domains,
]
def test_domains = test_domains_map[params.RELEASE_ID]

// Git - Clone properties
def checkout_to
def clone_timeout_minutes = 15

// Declare variables at global level
def parsing_rule
String properties_file = "${env.JOB_BASE_NAME}.properties"
def workspace
status_failure = 'FAILURE'

/*
*   Klocwork - Conmod
*
*/
String klocwork_server = 'kw-vni-otp.contiwan.com:8092' // TODO: update, probably kw-vni-otp.automotive-wan.com:8092
String klocwork_project = 'ConMod_Conti_Pckgs_sa515m_3y'

/*
*   Steam Map
*/
// Only Conmod Lines
def default_releases = [
    'otp-sa515m-thick-3.y',
    'conmod-sa515m-3.y',
    'conmod-sa515m-cl43-3.y',
    'conmod-sa515m-cl46-3.y',
    'conmod-sa515m-cl46r3-3.y',
    'conmod-sa515m-cl8r1-3.y',
    'conmod-sa515m-cl8r12-3.y',
]

String build_block = 'BUILD'
String review_block = 'REVIEW'
String test_block = 'TEST'

def stream_map = [
    (build_block):
    [
        'Build'           : default_releases,
        'GoogleTest'      : default_releases,
        'Klocwork'        : default_releases,
    ], /* build_block */
    (review_block):
    [
        'INIT'    : default_releases,
        'Review'  : default_releases,
        'CopyArtifacts'    : default_releases,
    ],
    (test_block):
    [
        'CreateExecutions' : default_releases,
        'TriggerTest'      : default_releases,
    ],
]

/* Set environment for all notes */
def env_list = [
/* From environment */
    'BUILD_LOG_URL=' + env.BUILD_URL,
    'BUILD_NUMBER=' + env.BUILD_NUMBER,
    'JENKINS_HOME=' + env.JENKINS_HOME,
    'JOB_BASE_NAME=' + env.JOB_BASE_NAME,
    'JOB_NAME=' + env.JOB_NAME,
/* From build parameters */
    'BASE_VERSION=' + params.BASE_VERSION,
    'CAS_TARGET_HW=' + params.CAS_TARGET_HW,
    'PROJECT=' + params.PROJECT,
    'RELEASE_ID=' + params.RELEASE_ID,
    'FLAVOR=' + params.FLAVOR,
/* From gerrit trigger*/
    'GERRIT_BRANCH=' + params.GERRIT_BRANCH,
    'GERRIT_CHANGE_ID=' + params.GERRIT_CHANGE_ID,
    'GERRIT_CHANGE_NUMBER=' + params.GERRIT_CHANGE_NUMBER,
    'GERRIT_CHANGE_OWNER_EMAIL=' + params.GERRIT_CHANGE_OWNER_EMAIL,
    'GERRIT_CHANGE_URL=' + params.GERRIT_CHANGE_URL,
    'GERRIT_PATCHSET_NUMBER=' + params.GERRIT_PATCHSET_NUMBER,
    'GERRIT_PATCHSET_REVISION=' + params.GERRIT_PATCHSET_REVISION,
    'GERRIT_PATCHSET_UPLOADER_EMAIL=' + params.GERRIT_PATCHSET_UPLOADER_EMAIL,
    'GERRIT_PROJECT=' + params.GERRIT_PROJECT,
    'GERRIT_REFSPEC=' + params.GERRIT_REFSPEC,
    'SEND_TO=' + params.GERRIT_CHANGE_OWNER_EMAIL + ',' + params.GERRIT_PATCHSET_UPLOADER_EMAIL + ',' + send_to,
/* From script */
    'BUILD_CLOBBER=' + build_clobber,
    'BUILD_STATUS=' + build_status,
    'DEPENDS_ON=' + depends_on,
    'FRAMEWORK_COMPILATION_ENABLED=' + framework_compilation_enabled,
    'FRAMEWORK_COMPILATION_STATUS=' + framework_compilation_status,
    'GERRIT_PATCHSET_STATUS=' + gerrit_patchset_status,    // This values is not provided by gerrit
    'GOOGLE_TEST_BUILD=' + google_test_build,
    'KLOCWORK_PROJECT=' + klocwork_project,
    'KLOCWORK_SERVER=' + klocwork_server,
    'KW_BUILD=' + kw_build,
    'KW_ISSUES=' + kw_issues,
    'REPO_DOWNLOAD_TYPE=' + repo_download_type,
    'RET_MAKE=' + ret_make,
    'RET_MAKE_IMAGE=' + ret_make_image,
    'TEST_TYPE=' + test_type,
    'UNTRACKED_FILES=' + untracked_files,
/* Build modifiers */
    'OTP_HOST_VERSION=' + otp_host_version,             // Enables the build to fetch arbitrary host versions/branches
    'OTP_TOOLCHAIN_VERSION=' + otp_toolchain_version,   // Enables the build to fetch arbitrary toolchain versions/branches
    'CAS_RWFS=' + cas_rwfs,                             // Enables the build to increase the system.ubifs by adding padding of 0's
]

/* prepare allowed stages */
build_stages = stream_map[build_block]
test_stages = stream_map[test_block]
review_stages = stream_map[review_block]

/* Global variables needed by parallel executions */
job_jenkins_path = [:]
job_jenkins_path_key = ''
executions = [:]
launched_jobs = [:]
job_base_name_map = [:]

/* Main Execution */
node(metrics_node)
{
    workspace = util.getWorkspace()
    checkout_to = "${workspace}/.launchers"
    env_list = util.updateList("WORKSPACE=${workspace}", env_list)
    checkout([
        $class: 'GitSCM',
            branches: [[name: "${devel_branch}"]],
            userRemoteConfigs: [[url: "${remote}", credentialsId: "${credentials}"]],
            extensions: [
                [$class: 'CloneOption', depth: 0, noTags: true, reference: '', shallow: true, timeout: clone_timeout_minutes],
                [$class: 'RelativeTargetDirectory', relativeTargetDir: "${checkout_to}"],
            ]
        ]
    )
    timestamps {
        /***********************************************/
        stage_name = 'INIT'
        /***********************************************/
        stage("${stage_name}") {
            if (review_stages[stage_name].contains(params.RELEASE_ID)) {
                withEnv(env_list) {
                    sh("python3 ${checkout_to}/gerrit_patchset_validator.py ${GERRIT_CHANGE_ID} init ${GERRIT_PATCHSET_REVISION} ${RELEASE_ID}")
                    util.saveEnvironment(workspace, properties_file, stash_name)
                    currentBuild.description = "${GERRIT_PROJECT} ${GERRIT_BRANCH}"
                } /* withEnv */
            } /* if */
        } /* stage */
    } /* timestamps */
} /* node */

node(build_node)
{
    /* WORKSPACE needs to be calculated for each node execution */
    workspace = util.getWorkspace()
    checkout_to = "${workspace}/.launchers"
    env_list = util.updateList("WORKSPACE=${workspace}", env_list)
    env_list = util.updateList("BUILD_FILES_URL=${workspace}", env_list)
    env_list = util.updateList('BASELINE_NAME=null', env_list)
    env_list = util.updateEnvironment(stash_name, properties_file, env_list)

    timestamps {
        checkout([
        $class: 'GitSCM',
            branches: [[name: "${devel_branch}"]],
            userRemoteConfigs: [[url: "${remote}", credentialsId: "${credentials}"]],
            extensions: [
                [$class: 'CloneOption', depth: 0, noTags: true, reference: '', shallow: true, timeout: clone_timeout_minutes],
                [$class: 'RelativeTargetDirectory', relativeTargetDir: "${checkout_to}"],
                ]
            ]
        )

        /***********************************************/
        stage_name = 'Build'
        /***********************************************/
        if (currentBuild.result != status_failure && build_stages[stage_name].contains(params.RELEASE_ID)) {
            stage("${stage_name}") {
                env_list = util.updateEnvironment(stash_name, properties_file, env_list)
                try {
                    withEnv(env_list) {
                        build_opts = "OTP_TOOLCHAIN_VERSION=${env.OTP_TOOLCHAIN_VERSION},OTP_HOST_VERSION=${env.OTP_HOST_VERSION},CAS_RWFS=${env.CAS_RWFS}"
                        /* The last parameters need to be passed including variable name to allow multiple optional values */
                        timeout(build_timeout_minutes) {
                            sh("bash ${checkout_to}/linux/review/HTP_PSV_BUILD.sh ${env.WORKSPACE} ${env.RELEASE_ID} ${env.PROJECT} ${env.BASE_VERSION} ${env.CAS_TARGET_HW} ${env.FLAVOR} ${env.BUILD_CLOBBER} ${env.BUILD_NUMBER} ${env.GERRIT_PROJECT} ${env.GERRIT_BRANCH} ${env.GERRIT_CHANGE_NUMBER} ${env.GERRIT_PATCHSET_NUMBER} ${env.GERRIT_REFSPEC} ${REPO_DOWNLOAD_TYPE} false DEPENDS_ON=${env.DEPENDS_ON} ${build_opts}")
                        } /* timeout */
                     } /* withEnv BUILD*/
                } /* try */
                catch (Exception err) {
                    if (err instanceof org.jenkinsci.plugins.workflow.steps.FlowInterruptedException) {
                        /* In case the patchset is aborted by a new execution, avoid set verdict  */
                        for (cause in err.getCauses()) {
                            shortdescription = cause.getShortDescription()
                            if (shortdescription =~ /(?i)aborted/) {
                                set_verdict = false
                                echo "skipping set verdict due to: ${shortdescription}"
                            }
                        } /* for */
                    } /* if instanceof */

                    currentBuild.result = status_failure
                    env_list = util.updateList('BUILD_STATUS=failed', env_list)
                } finally {
                    util.saveEnvironment(workspace, properties_file, stash_name)
                }
            } /* stage */
        } /* check stage */

        /***********************************************/
        stage_name = 'GoogleTest'
        /***********************************************/
        if (currentBuild.result != status_failure && build_stages[stage_name].contains(params.RELEASE_ID)) {
            stage("${stage_name}") {
                env_list = util.updateEnvironment(stash_name, properties_file, env_list)
                try {
                    unit_test_reports = 'tools/unittest/reports'
                    timeout(build_timeout_minutes) {
                        withEnv(env_list) {
                            sh("bash ${checkout_to}/linux/review/HTP_PSV_GTEST.sh ${env.WORKSPACE} ${env.RELEASE_ID} ${env.BASELINE_NAME} ${env.PROJECT} ${env.JOB_BASE_NAME} ${env.FLAVOR} ${env.BUILD_CLOBBER} ${env.GERRIT_CHANGE_NUMBER} ${env.GERRIT_PATCHSET_NUMBER} ${env.GERRIT_PROJECT} ")
                        } /* withEnv */
                        if (fileExists(unit_test_reports)) {
                            checkout([$class: 'GitSCM', branches: [[name: "${util.pipeline_branch}"]], userRemoteConfigs: [[url: "${util.pipeline_remote}", credentialsId: "${credentials}"]], extensions: [[$class: 'RelativeTargetDirectory', relativeTargetDir: "${workspace}/.pipeline-cm"]]])
                            dir("${workspace}/.pipeline-cm") {
                                echo '> utManager = new UnitTestReportManager()'
                                utManager = new UnitTestReportManager()
                                echo "> utManager.convergeReportFiles(${unit_test_reports},  '${env.WORKSPACE}', 'info', 'true')"
                                /* this execution fails to propagate HTML Publisher failures */
                                utManager.convergeReportFiles(unit_test_reports,  "${env.WORKSPACE}", 'info', 'true')
                            }
                        } else {
                            echo "No unit_test_reports available at ${unit_test_reports}"
                        } /* fileExists */
                    } /* timeout */
                } catch (Exception err) {
                    if (err instanceof org.jenkinsci.plugins.workflow.steps.FlowInterruptedException) {
                        /* In case the patchset is aborted by a new execution, avoid set verdict  */
                        for (cause in err.getCauses()) {
                            shortdescription = cause.getShortDescription()
                            if (shortdescription =~ /(?i)aborted/) {
                                set_verdict = false
                                echo "skipping set verdict due to: ${shortdescription}"
                            }
                        } /* for */
                    } else {
                        echo err.toString()
                    } /* if instanceof */

                    currentBuild.result = status_failure
                    env_list = util.updateList('BUILD_STATUS=failed', env_list)
                    env_list = util.updateList('GOOGLE_TEST_BUILD=1', env_list)
                } finally {
                    /* Always executed, otherwise it'll remain false on failure */
                    google_test_enabled = fileExists('google_test.properties')

                    util.saveEnvironment(workspace, properties_file, stash_name)
                    archiveArtifacts(artifacts: '*.properties', onlyIfSuccessful: false)
                } /* finally */

                /* diagnose the status code */
                echo "currentBuild.result=${currentBuild.result}"
            } /* stage */
        } /* check stage */

        /***********************************************/
        stage_name = 'Klocwork'
        /***********************************************/
        if (currentBuild.result != status_failure && build_stages[stage_name].contains(params.RELEASE_ID)) {
            stage("${stage_name}")
            {
                env_list = util.updateEnvironment(stash_name, properties_file, env_list)
                try {
                    withEnv(env_list) {
                        timeout(build_timeout_minutes) {
                            sh("bash ${checkout_to}/linux/review/HTP_PSV_KW.sh ${env.WORKSPACE} ${env.RELEASE_ID} ${env.BASELINE_NAME} ${env.PROJECT} ${env.JOB_BASE_NAME} ${env.GERRIT_CHANGE_NUMBER} ${env.GERRIT_PATCHSET_NUMBER} ${env.GERRIT_PROJECT} ${env.KLOCWORK_SERVER} ${env.KLOCWORK_PROJECT}")
                        } /* timeout */
                    } /* withEnv */
                } catch (err) {
                    if (err instanceof org.jenkinsci.plugins.workflow.steps.FlowInterruptedException) {
                        /* In case the patchset is aborted by a new execution, avoid set verdict  */
                        for (cause in err.getCauses()) {
                            shortdescription = cause.getShortDescription()
                            if (shortdescription =~ /(?i)aborted/) {
                                set_verdict = false
                                echo "skipping set verdict due to: ${shortdescription}"
                            }
                        } /* for */
                    } /* if instanceof */

                    currentBuild.result = status_failure
                    env_list = util.updateList('BUILD_STATUS=failed', env_list)
                    env_list = util.updateList('KW_BUILD=1', env_list)
                } finally {
                    util.saveEnvironment(workspace, properties_file, stash_name)
                    if (!default_releases.contains(params.RELEASE_ID)) {
                        deleteDir()
                    } /* mainlineish_list */
                 } /* finally */
            } /* stage */
        } /* check stage */

        /***********************************************/
        stage_name = 'CreateExecutions'
        /***********************************************/
        if (currentBuild.result != status_failure && test_stages[stage_name].contains(params.RELEASE_ID)) {
            stage("${stage_name}")
            {
                env_list = util.updateEnvironment(stash_name, properties_file, env_list)
                if (currentBuild.result != status_failure) {
                    onHandlingException('Handling executions creation')
                    {
                        withEnv(env_list) {
                            for (domain in test_domains) {
                                executions["${domain}"] = create_execution("${checkout_to}", domain, launched_jobs, env_list)
                            }
                        } /* withEnv */
                    } /* onHandlingException */
                } /* check currentBuild result */
            } /* stage */
        } /* check stage */
    } /* timestamp */
} /* build_node */

/***********************************************/
stage_name = 'TriggerTest'
/***********************************************/
if (currentBuild.result != status_failure && test_stages[stage_name].contains(params.RELEASE_ID)) {
    try {
        timestamps
        {
            stage("${stage_name}")
            {
                parallel executions
            } /* stage */
        } /* timestamp */
    } catch (err) {
        echo err.toString()
        currentBuild.result = status_failure
    } /* catch */
} /* check stage */

if (set_verdict) {
    node(metrics_node) {
        /* WORKSPACE needs to be calculated for each node execution */
        workspace = util.getWorkspace()
        deleteDir() /* Start with a clean workspace to handle artifacts */
        env_list = util.updateList("WORKSPACE=${workspace}", env_list)
        checkout_to = "${workspace}/.launchers"
        build_status = (currentBuild.result == status_failure) ? 'failed' : 'success'

        checkout([
            $class: 'GitSCM',
                branches: [[name: "${devel_branch}"]],
                userRemoteConfigs: [[url: "${remote}", credentialsId: "${credentials}"]],
                extensions: [
                    [$class: 'CloneOption', depth: 0, noTags: true, reference: '', shallow: true, timeout: clone_timeout_minutes],
                    [$class: 'RelativeTargetDirectory', relativeTargetDir: "${checkout_to}"],
                ]
            ]
        )

        /***********************************************/
        stage_name = 'CopyArtifacts'
        /***********************************************/
        if (review_stages[stage_name].contains(params.RELEASE_ID)) {
            stage("${stage_name}") {
                for (domain in test_domains) {
                    if (launched_jobs && launched_jobs["${domain}"]) {
                        // Exception inside for try to copy available artifacts, needed for report
                        onHandlingException("Handling copying artifacts from ${domain}") {
                            // Get 'build_number' from Build object metadata
                            build_number = launched_jobs["${domain}"].number.toString()
                            job_jenkins_path_key = job_base_name_map["${domain}"]
                            job_base_name = job_jenkins_path[job_jenkins_path_key]
                            copyArtifacts(projectName: job_base_name, selector: specific(build_number))
                        }
                    } else {
                        echo "Error: ${domain} execution was not launched"
                        currentBuild.result = status_failure
                    } /* check if built jobs */
                } /* for test_domains */
            } /* stage */
        } /* check stage */

        /***********************************************/
        stage_name = 'Review'
        /***********************************************/
        if (review_stages[stage_name].contains(params.RELEASE_ID)) {
            stage("${stage_name}")
            {
                env_list = util.updateEnvironment(stash_name, properties_file, env_list)
                env_list = util.build_status_validation(build_status, env_list)

                withEnv(env_list) {
                    /* Prepare Google Test Environment for review */
                    if (currentBuild.result != status_failure && build_stages['GoogleTest'].contains(params.RELEASE_ID)) {
                        onHandlingException('Handling copying artifacts for google test') {
                            copyArtifacts(projectName: "${env.JOB_BASE_NAME}", selector: specific("${env.BUILD_NUMBER}"))
                        } /* onHandlingException */
                    } /* GoogleTest */

                    launched_jobs_str = job_base_name_map ? job_base_name_map.values().join(',') : 'null'
                    timeout(util.one_hour_timeout) {
                        sh("python3 ${checkout_to}/gerrit_patchset_validator.py ${env.GERRIT_CHANGE_ID} review ${env.GERRIT_PATCHSET_REVISION} ${env.RELEASE_ID} ${env.RET_MAKE} ${env.RET_MAKE_IMAGE} ${launched_jobs_str} '${env.UNTRACKED_FILES}' ${env.KW_ISSUES} ${env.KW_BUILD} ${env.BASELINE_NAME} ${env.FRAMEWORK_COMPILATION_STATUS} ${framework_compilation_enabled} ${google_test_enabled} ${env.GOOGLE_TEST_BUILD}")
                    } /* timeout */

                    util.saveEnvironment(workspace, properties_file, stash_name)
                    currentBuild.description = "${env.BASELINE_NAME} ${env.GERRIT_PROJECT} ${env.GERRIT_BRANCH} ${env.GERRIT_CHANGE_NUMBER}:${env.GERRIT_PATCHSET_NUMBER} ${env.RET_MAKE} ${env.RET_MAKE_IMAGE}"
                } /* withEnv */
            } /* stage */
        } /* check stage */

        /* Print final result before parsing */
        echo "build_status=${build_status}"

        /* Run parser */
        parsing_rule = "${checkout_to}/config/parsing/psv_build"
        step([$class: 'LogParserPublisher', failBuildOnError: true, projectRulePath: parsing_rule, unstableOnWarning: true, useProjectRule: true])

        /* Print final result */
        echo "build_status=${build_status}"
    } /* node */
} /* end if set_verdict */
/* End Main Execution */

/*
 * Method definition
 */
def search_in_list(String element, List env_list) {
    for (env_elem in env_list) {
        if (element == env_elem) {
            return true
        }
    } /* for */
    return false
} /* search_in_list */

def onHandlingException(desc, Closure body) {
    echo "${desc}"
    try {
        body.call()
    }
    catch (hudson.AbortException e) {
        def m = e.message =~ /(?i)script returned exit code (\d+)/
        if (m) {
            def exitcode = m.group(1).toInteger()
            if (exitcode == 143) {
                echo 'Error: Patchset was aborted by a new execution.'
            } else if (exitcode >= 128) {
                throw e    //  killed because of abort, letting through
            } else {
                echo "Error: ${desc}: An error occured (${e}) marking build as FAILURE."
            }
            currentBuild.result = status_failure
        // Skip non fatal errors to deliver Gerrit report with available info
                } else if (e.message.contains('Failed to copy artifacts')) {
            echo "Unable to copy artifacts from ${job_base_name}"
            echo "Error: ${desc}: An error occured (${e}) marking build as UNSTABLE."
            currentBuild.result = status_failure
        } else {
            throw e    //  killed because of an unknown error
        }
    }
}

def create_execution(String checkout_to, String domain, launched_jobs, List global_env_list) {
    /*
    * Create a jenkins job execution for parallel triggers
    */
    List env_list = []
    List job_parameter_list = []
    def release_id = ''
    def job_base_name = ''
    def lerx_ptn = /(?i)((?:le|r)[\w\d\-\.]+)(?=-)/

    /* Parameters passed to the downstream jobs */
    withEnv(global_env_list) {
        release_id = "${env.RELEASE_ID}"
        job_parameter_list = [
                string(name: 'RELEASE_ID', value: release_id),
                string(name: 'BASELINE_NAME', value: "${env.BASELINE_NAME}"),
                string(name: 'BUILD_FILES_URL', value: "${env.BUILD_FILES_URL}"),
                string(name: 'BUILD_LOG_URL', value: "${env.BUILD_LOG_URL}"),
                string(name: 'TEST_TYPE', value: "${env.TEST_TYPE}"),
                string(name: 'GERRIT_PROJECT', value: "${env.GERRIT_PROJECT}"),
                string(name: 'GERRIT_CHANGE_URL', value: "${env.GERRIT_CHANGE_URL}"),
                string(name: 'GERRIT_CHANGE_NUMBER', value: "${env.GERRIT_CHANGE_NUMBER}"),
                string(name: 'GERRIT_PATCHSET_NUMBER', value: "${env.GERRIT_PATCHSET_NUMBER}"),
                string(name: 'GERRIT_CHANGE_OWNER_EMAIL', value: "${env.GERRIT_CHANGE_OWNER_EMAIL}"),
                string(name: 'GERRIT_PATCHSET_UPLOADER_EMAIL', value: "${env.GERRIT_PATCHSET_UPLOADER_EMAIL}"),
                string(name: 'DOMAIN', value: domain),
                string(name: 'SEND_TO', value: "${env.SEND_TO}"),
                string(name: 'JobPriority', value: '1'),
            ]
    }

    /* Determine the Jenkins job_name  based on domain*/
    release_id = release_id.toUpperCase()
    release_id = release_id.replaceFirst('OTP-', '')
    release_id = release_id.replaceAll('.Y', 'Y')
    release_id = release_id.replaceFirst(lerx_ptn, 'LE-RX')
    job_base_name = 'HTP-' + domain + '-' + release_id + '-CI-TEST'
    //Save job base name to copy artifacts later
    job_base_name_map[domain] = job_base_name

    /* Get the full Jenkins job_name */
    sh("python3 ${checkout_to}/jenkins_job_finder.py ${job_base_name} true")
    String properties_file = "${job_base_name}.properties"
    stash includes: "${properties_file}", name: job_base_name //Use job_base_name as stash
    env_list = util.updateEnvironment(job_base_name, properties_file, [])
    withEnv(env_list) {
        job_jenkins_path["${job_base_name}"] = env."${job_base_name}"
    }

    //.properties is only used here as bridge to save job_jenkins_path
    sh("[ -f ${properties_file} ] && rm ${properties_file}")

    def cmd = {
        println("Starting ${job_base_name} > ${job_parameter_list.toString()}")
        /* explicit 'wait: true' to wait until all launched Jobs finish
         * explicit 'propagate: false' to not mark parent as failed on child Jobs failure.
         */
        launched_jobs[domain] = build(
            job: job_jenkins_path[job_base_name],
            wait: true, propagate: false,
            parameters: job_parameter_list)
        println('Ending ' + job_base_name)
    }
    return cmd
}
