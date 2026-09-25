#!/usr/bin/env groovy
/******************************************************************************
*
*  (c) 2021-2024 Continental Automotive Systems, Inc., all rights reserved
*
*  All material contained herein is CONTINENTAL CONFIDENTIAL and PROPRIETARY.
*  Any reproduction of this material without written consent from
*  Continental Automotive Systems, Inc. is strictly forbidden.
*
*  Filename:  CONMOD-BUILD.groovy
*
*  Description: build Conmod
*
*******************************************************************************/
/* groovylint-disable DuplicateStringLiteral */

@Library('pipeline-global-library')
import org.continental.workflow.pipeline.UnitTestReportManager

// Our base ins the util.build_node_map as we need to categorize the builds
// Only Conmod Lines
def all_releases = [
    'otp-sa515m-thick-3.y',
    'conmod-sa515m-3.y',
    'conmod-sa515m-cl43-3.y',
    'conmod-sa515m-cl46-3.y',
    'conmod-sa515m-cl46r3-3.y',
    'conmod-sa515m-cl8r1-3.y',
    'conmod-sa515m-cl8r12-3.y',
    /* Feature Lines - QC CPLs */
    'conmod-sa515m-r18025.2-3.y',
    'conmod-sa515m-r18026.1-3.y'
]
//
// Nodes
//if(!util.build_node_map.containsKey(params.RELEASE_ID)) {
//    error "Build node not specified for ${params.RELEASE_ID}"
//}
// def build_node = util.build_node_map[params.RELEASE_ID]

def build_node = 'conmod_baseline_build && dsu16 && conmod'
def metrics_node = util.metrics_node

// Git - telematics-cm
def devel_branch = (params.DEVEL_BRANCH) ? params.DEVEL_BRANCH : 'conmod-cm'
def remote = 'buic-scm:p1/project/common/telematics-cm'
def credentials = 'f5612192-0817-422a-a13f-db929e0bd784'

// conmod-cm
def conmod_devel_branch = 'master'
def conmod_remote = 'buic-scm:p1/project/common/conmod-cm'

// Metrics
String build_user = 'uidg4627'
String filter = ''
String stash_name = 'build-properties'
String untracked_files = '0'
String warnings_only = 'false'
String jenkins_base_log_path = util.jenkins_base_log_path

// Git - clone properties
def checkout_to
def checkout_to_conmod
def clone_timeout_minutes = 20

// Timeouts
Integer integrated_timeout = util.one_hour_timeout

// Declare variables at global level
String parsing_rule = 'subaru'
String properties_file = "${env.JOB_BASE_NAME}.properties"
def workspace
//def target_hw_variant

// For Point Release execution
def point_release = (params.POINT_RELEASE) ? params.POINT_RELEASE : 'false'

// Auxiliar environment variables
// FIXED for HTP-CONMOD-SA515M-3Y-BUILD
def testing_master_jobname = 'Telematics/HTP-TEST-WRAPPER'
def hal_base_version = env.BASE_VERSION.replace('framework-', '')

/*
 *  This list is to look for warning and error messages inside the /logs/target
 *  folder which starts with any of these words.
 */
def packages = [ 'conti' ]

/*
 * SDK Constructor Generation
 */
String constructor_jobname = 'CONMOD-SDK-CONSTRUCTOR'

/*
*   stream_map:
*       splitted by nodes, probably one day everithing will be done on the same
*       machine avoiding the uso of multi-purposes build for a single objective
*/

def stream_map = [
    (build_node):
    [
        'Build'             : all_releases,
        'Triggers'          : all_releases,
        'GoogleTest'        : all_releases,
        'Documentation'     : all_releases,
        'Staging'           : all_releases,
        'Update Integrated' : all_releases,
        'Upload_to_Artifactory'         : all_releases
    ],
    (metrics_node):
    [
        'Metrics'           : all_releases,
    ],
]

/* Set environment for all notes */
def env_list = [
/* From environment */
    "BUILD_LOG_URL=${env.BUILD_URL}",
    "BUILD_NUMBER=${env.BUILD_NUMBER}",
    "JENKINS_HOME=${env.JENKINS_HOME}",
    "JOB_BASE_NAME=${env.JOB_BASE_NAME}",
    "JOB_NAME=${env.JOB_NAME}",
    "JOB_URL=${env.JOB_URL}",
/* From build parameters */
    "BASE_VERSION=${params.BASE_VERSION}",
    "BUILD_CLOBBER=${params.BUILD_CLOBBER}",
    "BUILD_NOTES=${params.BUILD_NOTES}",
    "BUILD_RPM=${params.BUILD_RPM}",
    "CAS_TARGET_HW=${params.CAS_TARGET_HW}",
    "MODEM_TAG=${params.MODEM_TAG}",
    "NEW_VERSION=${params.NEW_VERSION}",
    "PREVIOUS_BASELINE=${params.PREVIOUS_BASELINE}",
    "PROJECT=${params.PROJECT}",
    "PUSH_RESULTS=${params.PUSH_RESULTS}",
    "RELEASE_ID=${params.RELEASE_ID}",
    "SEND_TO=${params.SEND_TO}",
    "KW_ANALYSIS=${params.KW_ANALYSIS}",
    "UPDATE_BANNER=${params.UPDATE_BANNER}",
    "FLAVOR=${params.FLAVOR}",
/* From gerrit trigger*/
/* From script */
    'POINT_RELEASE=' + point_release,
    'FILTER=' + filter,
    "HAL_BASE_VERSION=${hal_base_version}",  // A new BASE_VERSION is required to tie the build to a HW (HAL)

    "PACKAGES=${packages.join(' ')}",
    "UNTRACKED_FILES=${untracked_files}",
    "WARNINGS_ONLY=${warnings_only}",
]

/* prepare allowed stages */
build_stages = stream_map[build_node]
metrics_stages = stream_map[metrics_node]

/* Main Execution */
node(build_node)
{
    workspace = util.getWorkspace()
    checkout_to = "${workspace}/.launchers"
    checkout_to_conmod = "${checkout_to}/conmod-cm"
    parsing_rule_path = "${checkout_to}/config/parsing/${parsing_rule}"
    try {
        timestamps
        {
            def check_path = "${workspace}/.repo"
            if (fileExists(check_path)) {
                deleteDir()   /* Cleaning for Next Execution */
            }
            // telematics-cm -> .launchers
            checkout([
                $class: 'GitSCM',
                    branches: [[name: "${devel_branch}"]],
                    userRemoteConfigs: [[url: "${remote}", credentialsId: "${credentials}"]],
                    extensions: [
                        [
                            $class: 'CloneOption',
                            depth: 0, noTags: true,
                            reference: '',
                            shallow: true,
                            timeout: clone_timeout_minutes
                        ],
                        [$class: 'RelativeTargetDirectory', relativeTargetDir: "${checkout_to}"],
                    ]
                ]
            )
            // conmod-cm -> .launchers/conmod-cm
            checkout([
                $class: 'GitSCM',
                    branches: [[name: "${conmod_devel_branch}"]],
                    userRemoteConfigs: [[url: "${conmod_remote}", credentialsId: "${credentials}"]],
                    extensions: [
                        [
                            $class: 'CloneOption',
                            depth: 0, noTags: true,
                            reference: '',
                            shallow: true,
                            timeout: clone_timeout_minutes
                        ],
                        [$class: 'RelativeTargetDirectory', relativeTargetDir: "${checkout_to_conmod}"],
                    ],
                ]
            )
            /***********************************************/
            stage_name = 'Build'
            /***********************************************/
            if (currentBuild.result != 'FAILURE' && build_stages[stage_name].contains(params.RELEASE_ID)) {
                stage("${stage_name}")
                {
                    env_list.add('WORKSPACE=' + workspace)
                    withEnv(env_list)
                    {
                        sh("bash ${checkout_to}/linux/pipeline/HTP_BASE_BUILD.sh ${env.WORKSPACE} ${env.RELEASE_ID} ${env.PROJECT} ${env.BASE_VERSION} ${env.CAS_TARGET_HW} ${env.FLAVOR} ${env.NEW_VERSION} ${env.PREVIOUS_BASELINE} ${env.MODEM_TAG} ${env.BUILD_CLOBBER} ${env.BUILD_RPM} ${env.UPDATE_BANNER} ${env.PUSH_RESULTS} ${env.BUILD_NUMBER} ${env.POINT_RELEASE}")
                        save_environment(workspace, properties_file, stash_name)

                        if (fileExists('change-log.txt')) {
                            archiveArtifacts 'change-log.txt'
                        }
                    } /* withEnv */
                } /* stage */
            } /* check stage */

            /***********************************************/
            stage_name = 'Triggers'
            /***********************************************/
            if (build_stages[stage_name].contains(params.RELEASE_ID)) {
                stage("${stage_name}")
                {
                    env_list = update_environment(stash_name, properties_file, env_list)
                    withEnv(env_list)
                    {
                        /* Deploy images to make them avialable for testing team */
                        sh("bash ${checkout_to}/linux/pipeline/HTP_BASE_DEPLOY.sh ${env.BASELINE_NAME} ${env.BUILD_FILES_URL} ${env.PUSH_RESULTS} ${env.RELEASE_ID} ${env.JOB_BASE_NAME} true")

 /*++++++++++++++++++++++++++++++++++ Tentative to be removed +++++++++++++ */
                                /* Refactoring Existing Variants */
 /*                     target_hw_variant = TARGET_HW_VARIANTS.tokenize(' ')
                        if (target_hw_variant.size() && env.PUSH_RESULTS  == 'true') {
                            for (hw_variant in target_hw_variant) {
                                // jobname & release id
                                hw_variant_jobname = get_variant_jobname("${checkout_to}", workspace, env.JOB_BASE_NAME, env.BASE_VERSION, hw_variant)
                                hw_variant_release_id = env.PROJECT + '-' + hw_variant + '-' + env.BASE_VERSION

                                // "REFACTORING" executions have to be triggered with push_result equal to "false" to avoid cyclical issues.
                                parameter_list = [
                                    string(name: 'PROJECT', value: env.PROJECT),
                                    string(name: 'BASE_VERSION', value: env.BASE_VERSION),
                                    string(name: 'CAS_TARGET_HW', value: hw_variant),
                                    string(name: 'NEW_VERSION', value: env.BASELINE_NAME),
                                    string(name: 'RELEASE_ID', value: hw_variant_release_id),
                                    string(name: 'REFACTORING', value: env.BASELINE_NAME),
                                    string(name: 'PUSH_RESULTS', value: 'false'),
                                    string(name: 'SEND_TO', value: env.SEND_TO),
                                ]
                                echo "> Trigerring '${hw_variant_jobname}' >${parameter_list.toString()}"
                                build job: hw_variant_jobname,
                                    wait: false,
                                    parameters: parameter_list
                            } /* hw_variants */
 /*                       } /* Closing Refactoring */
 /*++++++++++++++++++++++++++++++++++  Tentative to be removed +++++++++++++ */

                        /* Start test jobs */
                        parameter_list = [
                            string(name: 'BASELINE_NAME', value: env.BASELINE_NAME),
                            string(name: 'BUILD_FILES_URL', value: env.BUILD_FILES_URL),
                            string(name: 'CAS_TARGET_HW', value: env.CAS_TARGET_HW),
                            string(name: 'RELEASE_ID', value: env.RELEASE_ID),
                            string(name: 'SEND_TO', value: env.SEND_TO),
                        ]
                        echo "> Trigerring '${testing_master_jobname}' >${parameter_list}"
                        build job: testing_master_jobname,
                              wait: false,
                              parameters: parameter_list

                        /* This value gets calculated at 'Build' stage */
                        if (env.TRIGGER_MODEM_PIPELINE == 'true') {
                            sh("""python3 ${checkout_to}/jenkins_trigger_modem.py ${env.RELEASE_ID} ${env.CAS_TARGET_HW} ${env.BUILD_RPM} ${env.PUSH_RESULTS} '${env.SEND_TO}'""")
                        } /* modem_trigger */
                    } /* withEnv */
                } /* stage */
            } /* check stage */

            /***********************************************/
            stage_name = 'GoogleTest'
            /***********************************************/
            if (build_stages[stage_name].contains(params.RELEASE_ID)) {
                checkout([$class: 'GitSCM', branches: [[name: "${util.pipeline_branch}"]], userRemoteConfigs: [[url: "${util.pipeline_remote}", credentialsId: "${credentials}"]], extensions: [[$class: 'RelativeTargetDirectory', relativeTargetDir: "${workspace}/.pipeline-cm"]]])
                unit_test_reports = "${env.WORKSPACE}/tools/unittest/reports"
                stage("${stage_name}")
                {
                    env_list = update_environment(stash_name, properties_file, env_list)
                    withEnv(env_list)
                    {
                        sh("bash ${checkout_to}/linux/review/HTP_PSV_GTEST.sh ${env.WORKSPACE} ${env.RELEASE_ID} ${env.BASELINE_NAME} ${env.PROJECT} ${env.JOB_BASE_NAME} ${env.FLAVOR}")
                        dir("${workspace}/.pipeline-cm") {
                            echo 'utManager = new UnitTestReportManager()'
                            utManager = new UnitTestReportManager()
                            echo "utManager.convergeReportFiles('tools/unittest/reports/',  '${env.WORKSPACE}', 'info', 'true')"
                            utManager.convergeReportFiles('tools/unittest/reports/',  "${env.WORKSPACE}", 'info', 'true')
                        }
                    } /* withEnv */
                } /* stage */
            } /* check stage */

            /***********************************************/
            stage_name = 'Documentation'
            /***********************************************/
            if (build_stages[stage_name].contains(params.RELEASE_ID)) {
                stage("${stage_name}")
                {
                    env_list = update_environment(stash_name, properties_file, env_list)
                    withEnv(env_list)
                    {
                        sh("bash ${checkout_to}/linux/pipeline/HTP_BASE_DOCUMENTATION.sh ${env.WORKSPACE} ${env.RELEASE_ID} ${env.BASELINE_NAME} ${env.PREVIOUS_BASELINE} ${env.PUSH_RESULTS} ${env.BUILD_LOG_URL} ${env.POINT_RELEASE} ${env.FLAVOR}")
                        save_environment(workspace, properties_file, stash_name)
                    } /* withEnv Documentation*/
                } /* stage */
            } /* check stage */

            /***********************************************/
            stage_name = 'Staging'
            /***********************************************/
            if (build_stages[stage_name].contains(params.RELEASE_ID)) {
                stage("${stage_name}") {
                    env_list = update_environment(stash_name, properties_file, env_list)
                    withEnv(env_list) {
                        sh("bash ${checkout_to}/linux/pipeline/HTP_BASE_DEPLOY.sh ${env.BASELINE_NAME} ${env.BUILD_FILES_URL} ${env.PUSH_RESULTS} ${env.RELEASE_ID} ${env.JOB_BASE_NAME} false ${env.POINT_RELEASE}")

                        /* SDK Suite Creation */
                        if ((env.POINT_RELEASE ==  'true' || env.PUSH_RESULTS == 'true')) {
                            /* Definition of SDK RELEASE ID */
                            String base_version = env.BASE_VERSION.replace('rc-2.y', '2.y')

                            /* SDK Constructor for thick baselines */
                            if (params.RELEASE_ID =~ 'otp-sa515m-thick') {
                                constructor_jobname = 'Telematics/SDK-CONSTRUCTOR'
                            }

                            String CONMOD_CM = 'master'

                            /*Start sdk-constructor job */
                            parameter_list = [
                                string(name: 'BASE_VERSION', value: base_version),
                                string(name: 'CAS_TARGET_HW', value: env.CAS_TARGET_HW),
                                string(name: 'RELEASE_ID', value: env.RELEASE_ID),             /* Release Id for SDK Constructor */
                                string(name: 'BASELINE_VERSION', value: env.BASELINE_NAME),    /* For the SDK Constructor, baseline_version is the same as the baseline_name */
                                string(name: 'SEND_TO', value: env.SEND_TO),
                                string(name: 'CM_BRANCH', value: CONMOD_CM),
                                string(name: 'PREVIOUS_BASELINE', value: env.PREVIOUS_BASELINE),
                                string(name: 'KLOCWORK', value: env.KW_ANALYSIS),
                                string(name: 'FLAVOR', value: env.FLAVOR)
                            ]

                            echo "> SDK Constructor Trigger '${constructor_jobname}' > ${parameter_list}"
                            build job: constructor_jobname,
                                  wait: false,
                                  parameters: parameter_list
                        } /* End of SDK Suite Creation */
                        // Workarea check
                        def CID_RET_CODE = sh(
                            script: "python3 ${checkout_to_conmod}/check_internet_downloads.py ${env.WORKSPACE} ${env.BASELINE_NAME}",
                            returnStatus: true
                        )
                        if (CID_RET_CODE) {
                            sh("echo 'Warning: Check internet downloads inside workarea failed!'")
                        }
                    } /* withEnv */
                } /* stage */
            } /* check stage */

            /***********************************************/
            stage_name = 'Update Integrated'
            /***********************************************/
            if (build_stages[stage_name].contains(params.RELEASE_ID)) {
                stage("${stage_name}") {
                    env_list = util.updateEnvironment(stash_name, properties_file, env_list)
                    withEnv(env_list) {
                        if (env.PUSH_RESULTS  == 'true') {
                            /*
                             * From time to time JIRA hangs completely and update_integratedInto_to_baseline has not
                             * watchdog mechanism to kill the process.
                             */
                            timeout(integrated_timeout) {
                                sh("python3 ${checkout_to}/update_integratedInto_to_baseline.py ${env.RELEASE_ID} ${env.BASELINE_NAME}")
                            }
                        } /* env.PUSH_RESULTS */
                    } /* withEnv */
                } /* stage */
            } /* check stage */
        } /* timestamp */
    } catch (err) {
        echo err.toString()
        currentBuild.result = 'FAILURE'
        env_list = update_list("BUILD_NOTES=Failed_on_${stage_name}", env_list)
    } finally {
        save_environment(workspace, properties_file, stash_name)
        env_list = update_environment(stash_name, properties_file, env_list)
        withEnv(env_list)
        {
            currentBuild.description = "${env.BASELINE_NAME}"
            step([$class: 'LogParserPublisher', failBuildOnError: true, projectRulePath: parsing_rule_path, unstableOnWarning: false, useProjectRule: true])
        } /* withEnv */
    } /* finally */
}  /* node */
/*
* Metrics
*/
node(metrics_node)
{
    workspace = util.getWorkspace()
    checkout_to = "${workspace}/.launchers"
    parsing_rule_path = "${checkout_to}/config/parsing/subaru"
    build_status = (currentBuild.result == 'FAILURE') ? 'failed' : 'success'

    checkout([
        $class: 'GitSCM',
            branches: [[name: "${devel_branch}"]],
            userRemoteConfigs: [[url: "${remote}", credentialsId: "${credentials}"]],
            extensions: [
                [
                    $class: 'CloneOption',
                    depth: 0, noTags: true,
                    reference: '',
                    shallow: true,
                    timeout: clone_timeout_minutes
                ],
                [$class: 'RelativeTargetDirectory', relativeTargetDir: "${checkout_to}"],
            ]
        ]
    )

    try {
        /***********************************************/
        stage_name = 'Metrics'
        /***********************************************/
        if (metrics_stages[stage_name].contains(params.RELEASE_ID)) {
            stage("${stage_name}")
            {
                env_list = util.updateEnvironment(stash_name, properties_file, env_list)
                env_list.add('BUILD_STATUS=' + build_status)
                env_list = util.updateList('WORKSPACE=' + workspace, env_list)
                withEnv(env_list)
                {
                    // Copy the log_content generated by the console parser
                    node('tp_buic-jenkins-dpk-1') {
                        def baseline_doc_dir = "/u01/app/jenkins/documents/${env.RELEASE_ID}/${env.BASELINE_NAME}"

                        /*
                         *  The remote home directory needs to be calculated as follows:
                         *     1) Remove the server from the URL
                         *     2) Attach the 'builds' level and the build number
                         *     3) Append the root base for the master slave
                         */
                        URI url = new URI("${JOB_URL}")
                        def jenkins_log_path = "${url.getPath().replace('job', 'jobs')}"
                        jenkins_log_path = "${jenkins_log_path}builds/${env.BUILD_NUMBER}"
                        jenkins_log_path = "${jenkins_base_log_path}/${jenkins_log_path}"

                        try {
                            sh("rsync -av ${jenkins_log_path}/log_content.html ${build_user}@${metrics_node}:${baseline_doc_dir}")
                        }
                        catch (Exception err) {
                            echo err.toString()
                            echo 'error: retrieval of log_content failed, check the host authentication string'
                        }
                    } /* node */

                    sh("""bash ${checkout_to}/linux/pipeline/HTP_BASE_METRICS.sh ${env.WORKSPACE} ${env.RELEASE_ID} ${env.BASELINE_NAME} ${env.PREVIOUS_BASELINE} ${env.CAS_TARGET_HW} ${env.BUILD_LOG_URL} ${env.WARNINGS_ONLY} '${env.PACKAGES}' ${env.FILTER}""")
                    // sh("""python3 ${checkout_to}/build_email_generator.py ${env.RELEASE_ID} ${env.BASELINE_NAME} ${env.BUILD_LOG_URL} ${env.BUILD_FILES_URL} '${env.BUILD_NOTES}' '${env.SEND_TO}' ${env.BUILD_STATUS}""")
                    util.saveEnvironment(workspace, properties_file, stash_name)
                } /* withEnv */
            } /* stage */
        } /* check stage */
    } catch (err) {
        echo err.toString()
        currentBuild.result = 'FAILURE'
    } finally {
        /* Parser output has to be the last step so we can catch problems with metics and builds */
        step([$class: 'LogParserPublisher', failBuildOnError: true, projectRulePath: parsing_rule_path, unstableOnWarning: false, useProjectRule: true])
    } /* finally */
} /* node */
/*
 * Method definition
 */
def update_list(String element, List env_list) {
    // Scripts not permitted to use method java.util.List set
    // Scripts not permitted to use DefaultGroovyMethods each | eachWithIndex
    env_list_clone = []

    def found = false
    def element_key = element.tokenize('=').getAt(0)
    def element_value = element.tokenize('=').getAt(1)

    for (env in env_list) {
        def env_key = env.tokenize('=').getAt(0)
        def env_value = env.tokenize('=').getAt(1)

        if (!found && element_key == env_key) {
            found = true
            if (element_value != env_value) {
                print "INFO: overwriting list element ${env_key}"
                echo "'${env_value}' --> '${element_value}'"
                env_value = element_value
                // Scripts not permitted to use method java.util.Map remove
                //  properties_map.remove(element_key)
            }
        }
        env_list_clone.add("${env_key}=${env_value}")
    } /* for */

    if (!found ) {
        echo "Add new element ${element}"
        env_list_clone.add(element)
    } /* if not updated  */

    echo env_list_clone.toString()
    return env_list_clone
} /* update_list */

def save_environment(String workspace, String properties_file, String stash_name) {
    // This helps in case the workspace is different for the job
    // e.g: concurrent executions
    if (isUnix()) {
        sh("[ -e ./${properties_file} ] || cp -vf ${workspace}/${properties_file} .")
    } else {
        bat("if not exist ${properties_file} copy ${workspace}\\${properties_file}")
    }
    echo "stash includes: ${properties_file}, name: stash_name"
    stash includes: "${properties_file}", name: stash_name
} /* save_environment */

/*
 * Merges the env_list with the contents of the un-stashed properties file
 */
def update_environment(String stash_name, String properties_file, ArrayList env_list) {
    /* is there a way to get the un-stashed files in a String/List? */
    unstash "${stash_name}"

    /* parse a pseudo properties_map from a file */
    def properties = readFile("${properties_file}").tokenize('\n')

    // Scripts not permitted to use method java.util.List set
    // Scripts not permitted to use DefaultGroovyMethods each | eachWithIndex
    env_list_clone = []

    /*
     * Update the values in the environment list with those present in the properties map
     */
    for (environment in env_list) {
        def environment_key = environment.tokenize('=').getAt(0)
        def environment_value = environment.tokenize('=').getAt(1)

        for (property in properties) {
            def property_key = property.tokenize('=').getAt(0)
            def property_value = property.tokenize('=').getAt(1)

            /* Check for null */
            property_value = property_value ?: ' '

            if (environment_key == property_key && environment_value != property_value) {
                echo "INFO: overwriting property ${property_key}"
                echo "'${environment_value}' --> '${property_value}'"
                environment_value = property_value
                // Scripts not permitted to use method java.util.Map remove
                //  properties_map.remove(element_key)
            }
        } /* for properties_map */
        env_list_clone.add("${environment_key}=${environment_value}")
    } /* for env_list */

    /*
     * Now that all values in the environment_list were updated against the properties stored in the stash
     * we shall continue with the new values present on the properties list but not on the environment
     */
    for (property in properties) {
        def exists = false
        def property_key = property.tokenize('=').getAt(0)
        def property_value = property.tokenize('=').getAt(1)

        /* Check for null */
        property_value = property_value ?: ' '

        for (environment in env_list) {
            def environment_key = environment.tokenize('=').getAt(0)

            /* mark tag as already present */
            if (property_key == environment_key) {
                /* TODO: add a break */
                exists = true
            }
        } /* for env_list */

        if (!exists) {
            echo "INFO: adding new environment value ${property_key}"
            env_list_clone.add("${property_key}=${property_value}")
        } /* if not updated  */
    } /* for properties_map */

    echo env_list_clone.toString()
    return env_list_clone
} /* update_environment  */

def get_variant_jobname(String checkout_to, String workspace, String job_basename, String base_version, String variant) {
    '''
       Construction and verification of pipeline names.
    '''
    def domain = ''
    def verdict = ''

    /* Determine the Jenkins job_basename based on variant*/
    /* Job name MUST be in Uppercase */
    domain = job_basename.split('-')[1]                                   // APP
    new_base_version = base_version.replaceAll('\\.y', 'Y')               // 3.y -> 3Y / sa515m-3.y -> sa515m-3Y
    type = job_basename.split('-')[-1]                                    // BUILD
    filtered_job_basename = 'HTP-' + domain + '-' + variant + '-' + new_base_version + '-' + type
    filtered_job_basename = filtered_job_basename.toUpperCase()

    /* Verification of job's existence */
    sh("python3 ${checkout_to}/jenkins_job_finder.py ${filtered_job_basename} false true")
    verdict = readFile("${workspace}/${filtered_job_basename}")

    if (verdict.contains('false')) {
        error "${filtered_job_basename} doesn't exist"
    }
    return filtered_job_basename
} /* get_variants_jobnames*/
