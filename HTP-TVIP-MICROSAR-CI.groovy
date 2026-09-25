#!/usr/bin/env groovy
/******************************************************************************
*
*  (c) 2021 Continental Automotive Systems, Inc., all rights reserved
*
*  All material contained herein is CONTINENTAL CONFIDENTIAL and PROPRIETARY.
*  Any reproduction of this material without written consent from
*  Continental Automotive Systems, Inc. is strictly forbidden.
*
*  Filename:  HTP-TVIP-MICROSAR-CI.groovy
*
*  Description: CI build validations for telematics linux
*
*******************************************************************************/
/****************************************************************************
                      SCRIPT PARAMETERS AND VARIABLES
*****************************************************************************/
/* groovylint-disable NestedForLoop */
// Where to build
if (util.ci_tvip_build_node_map[params.BUILD_CONFIG]) {
    build_node = util.ci_tvip_build_node_map[params.BUILD_CONFIG]
} else {
    error "No build_node has been defined for: ${params.BUILD_CONFIG}"
}
String metrics_node = util.metrics_node
String patch_node = util.m4_patch_node

// Git - telematics-cm
def devel_branch = params.DEVEL_BRANCH ?: 'jenkins_working'
def remote = 'buic-scm:p1/project/common/telematics-cm'
def credentials = 'f5612192-0817-422a-a13f-db929e0bd784'

// Git - conti-tvip-microsar
def tvip_branch = params.GERRIT_REFSPEC
def remote_tvip = 'buic-scm:p1/package/conti/conti-tvip-microsar'

// Git - Clone properties
def checkout_to
def clone_timeout_minutes = 15

// Constants
String default_recipents = '07_WW_MG_TP_INT,07_ww_mg_tp_automata,jacob.palacios'
def patch_relation = util.m4_patch_relation
def allowed_patch_releases = util.m4_patch_relation.keySet()
String _path = '' // To concatenate strings on windows nodes to comply with LineLength rule
String _cmd = ''  // To concatenate strings on windows nodes to comply with LineLength rule
String _execKey = '' // To concatenate strings for parallel execution ids

// Metrics
def build_status = 'success'
def build_timeout_minutes = 45
def klocwork_timeout_minutes = 120
def patch_timeout_minutes = 20
def google_test_build = '0'
def kw_build = '0'
def kw_issues = '-1'
def send_to = params.SEND_TO ?: default_recipents
def set_verdict = true
String stash_name = 'build-properties'
def untracked_files = '0'
def baseline_name = ''
def baseline_name_config = ''
String google_test_enabled = 'false'

// Testing
String SYS_domain = 'SYS'
String PKG_domain = 'PKG'
List targeted_ci_domains = [SYS_domain, PKG_domain]
List allowed_ci_test = get_allowed_test_releases(util.m4_patch_relation, util.allowed_m4_ci_testing)

// Declare variables at global level
String properties_file = "${env.JOB_BASE_NAME}.properties"
def parsing_rule
def workspace
status_failure = 'FAILURE'
def checkout_extensions = [[$class: 'CleanBeforeCheckout']]

// Klockwork
String klocwork_project = ''
String klocwork_server = ''
if (klocwork.project_map.containsKey(params.BUILD_CONFIG)) {
    klocwork_project = klocwork.project_map["${params.BUILD_CONFIG}"]['project_vuc']
    klocwork_server = klocwork.project_map["${params.BUILD_CONFIG}"]['server']
}

// Steam Map
def default_releases = ['tvip_microsar']
String build_block = 'BUILD'
String review_block = 'REVIEW'
String test_block = 'TEST'

def stream_map = [
    (build_block):
    [
        'Bootstrap'       : default_releases,
        'Build'           : default_releases,
        'Klocwork'        : default_releases,
        'Patch'           : default_releases,
    ],
    (review_block):
    [
        'Init'            : default_releases,
        'Review'          : default_releases,
        'CopyArtifacts'   : allowed_ci_test,
    ],
    (test_block):
    [
        'CreateExecutions' : allowed_ci_test,
        'TriggerTest'      : allowed_ci_test,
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
    'BUILD_CONFIG=' + params.BUILD_CONFIG,
    'BUILD_NOTES=' + params.BUILD_NOTES,
    'RELEASE_ID=' + params.RELEASE_ID,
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
    'BUILD_STATUS=' + build_status,
    'GOOGLE_TEST_BUILD=' + google_test_build,
    'KLOCWORK_PROJECT=' + klocwork_project,
    'KLOCWORK_SERVER=' + klocwork_server,
    'KW_BUILD=' + kw_build,
    'KW_ISSUES=' + kw_issues,
    'UNTRACKED_FILES=' + untracked_files,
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

/****************************************************************************
                             MAIN EXECUTION
*****************************************************************************/
node(metrics_node)
{
    workspace = util.getWorkspace()
    checkout_to = "${workspace}/.launchers"
    env_list = util.updateList("WORKSPACE=${workspace}", env_list)
    checkout([
        $class: 'GitSCM',
            branches: [[name: "${devel_branch}"]],
            userRemoteConfigs: [[url: "${remote}", credentialsId: "${credentials}"]],\
            extensions: [
                [$class: 'CloneOption', depth: 0, noTags: true, reference: '',\
                shallow: true, timeout: clone_timeout_minutes],\
                [$class: 'RelativeTargetDirectory', relativeTargetDir: "${checkout_to}"],
            ]
        ]
    )
    timestamps
    {
        /***********************************************/
        stage_name = 'Init'
        /***********************************************/
        stage("${stage_name}") {
            if (review_stages[stage_name].contains(params.RELEASE_ID)) {
                withEnv(env_list) {
                    sh("python3 ${checkout_to}/gerrit_patchset_validator.py ${GERRIT_CHANGE_ID} init \
                       ${GERRIT_PATCHSET_REVISION} ${RELEASE_ID}")
                    util.saveEnvironment(workspace, properties_file, stash_name)
                    currentBuild.description = "${GERRIT_PROJECT} ${GERRIT_BRANCH}"
                } /* withEnv */
            } /* if */
        } /* stage */
    } /* timestamps */
} /* metrics node */

node(build_node)
{
    if (pwd() =~ /@[0-9]+$/) {
        error 'Another build is already running. Only one concurrent build is allowed.'
    }
    timestamps {
        /***********************************************/
        stage_name = 'Bootstrap'
        /***********************************************/
        if (build_stages[stage_name].contains(params.RELEASE_ID)) {
            stage("${stage_name}")
            {
                /* WORKSPACE needs to be calculated for each node execution */
                workspace = util.getWorkspace()
                checkout_to = "${workspace}\\telematics-cm"
                env_list = util.updateList("WORKSPACE=${workspace}", env_list)
                env_list = util.updateList("BUILD_FILES_URL=${workspace}", env_list)
                git_cleanup_script = "${workspace}\\telematics-cm\\cmlib\\util\\git_cleanup.py"

                bat("IF EXIST ${git_cleanup_script} python3 ${git_cleanup_script} \"${workspace}\"")

                try {
                    // Download conti-tvip-microsar conti-tvip-vuc
                    git credentialsId: credentials, url: remote_tvip
                    checkout poll: false, scm: [$class: 'GitSCM', branches: [[name: "${tvip_branch}"]],\
                    doGenerateSubmoduleConfigurations: false, extensions: checkout_extensions,\
                    submoduleCfg: [], userRemoteConfigs: [[credentialsId: "${credentials}",\
                    url: "${remote_tvip}",  name: 'origin',\
                    refspec: "${GERRIT_REFSPEC}:${GERRIT_REFSPEC}"]]]

                    // Download telematics-cm
                    checkout poll: false, scm: [$class: 'GitSCM', branches: [[name: "${devel_branch}"]],\
                    doGenerateSubmoduleConfigurations: false, extensions: [[$class: 'RelativeTargetDirectory',\
                    relativeTargetDir: "${checkout_to}"]], submoduleCfg: [],\
                    userRemoteConfigs: [[credentialsId: "${credentials}", url: "${remote}"]]]

                    /* Baseline name is calculated at fetch time */
                    baseline_name = get_baseline_name()
                    baseline_name = "${baseline_name}${baseline_name_config}"
                } catch (err) {
                    echo err.toString()
                    env_list.add('BUILD_STATUS=failed')
                    currentBuild.result = 'FAILURE'
                } /* catch */
                finally {
                    env_list = util.updateList("BASELINE_NAME=${baseline_name}", env_list)
                    _path = "\\\\dpfs01p1\\didt6639\\TELEMATICS_PLATFORM\\Jenkins\\Builds\\ZUD6265G\\${env.JOB_BASE_NAME}"
                    stage_location = _path + "\\${params.GERRIT_CHANGE_NUMBER}\\${params.GERRIT_PATCHSET_NUMBER}"
                }
            }
        } /* check release-id */

        /***********************************************/
        stage_name = 'Build'
        /***********************************************/
        if (currentBuild.result != status_failure) {
            stage("${stage_name}")
            {
                if (build_stages[stage_name].contains(params.RELEASE_ID)) {
                    try {
                        withEnv(env_list) {
                            timestamps {
                                bat("IF NOT EXIST ${stage_location} MKDIR ${stage_location}")
                                timeout(build_timeout_minutes) {
                                    _cmd = "python3 ${checkout_to}\\build_tvip_microsar.py ${env.WORKSPACE} "
                                    _cmd = _cmd + "${env.RELEASE_ID} ${env.JOB_BASE_NAME} ${env.BASELINE_NAME} "
                                    bat(_cmd + "\"${stage_location}\"")
                                } /* timeout */
                            } /* timestamps */
                        } /* withEnv */
                    } catch (err) {
                        echo err.toString()
                        _cmd = "ROBOCOPY ${workspace} ${stage_location} *.err /NP /NDL /S /MIN:1 & IF %ERRORLEVEL% "
                        bat(_cmd + 'LEQ 3 SET ERRORLEVEL=0')
                        env_list.add('BUILD_STATUS=failed')
                        currentBuild.result = 'FAILURE'
                    } finally {
                        _cmd = "IF EXIST ${workspace}\\execute.log COPY ${workspace}\\execute.log ${stage_location}"
                        bat(_cmd + "\\${baseline_name}_build.log")
                        _cmd = "IF EXIST ${workspace}\\Metrics.log COPY ${workspace}\\Metrics.log ${stage_location}"
                        bat(_cmd + '\\Metrics.log')
                        util.saveEnvironment(workspace, properties_file, stash_name)
                    }
                } /* check release-id */
            } /* stage */
        } /* check currentBuild result */

        /***********************************************/
        stage_name = 'Klocwork'
        /***********************************************/
        if (currentBuild.result != status_failure && build_stages[stage_name].contains(params.RELEASE_ID)) {
            stage("${stage_name}")
            {
                env_list = util.updateEnvironment(stash_name, properties_file, env_list)
                try {
                    withEnv(env_list) {
                        timeout(klocwork_timeout_minutes) {
                            _cmd = "python3 ${workspace}\\telematics-cm\\windows\\tvip\\run_tvip_klocwork.py "
                            _cmd = _cmd + "${workspace} ${env.RELEASE_ID} ${env.BASELINE_NAME} ${env.JOB_BASE_NAME} "
                            _cmd = _cmd + "${env.KLOCWORK_SERVER} ${env.KLOCWORK_PROJECT} 1 "
                            _cmd = _cmd + "${env.GERRIT_CHANGE_NUMBER} ${env.GERRIT_PATCHSET_NUMBER} "
                            bat(_cmd + "${env.GERRIT_PROJECT}")
                        } /* timeout */
                    } /* withEnv */
                } catch (err) {
                    if (err instanceof org.jenkinsci.plugins.workflow.steps.FlowInterruptedException) {
                        /* In case the patchset is aborted by a new execution, avoid set verdict  */
                        for (cause in err.getCauses()) {
                            shortdescription = cause.getShortDescription()
                            if (shortdescription =~ /(?i)Aborted by new patch set/) {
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
                    deleteDir()
                 } /* finally */
            } /* stage */
        } /* check stage */
    } /* timestamp */
} /* build_node */

if (set_verdict) {
    node(patch_node) {
        if (pwd() =~ /@[0-9]+$/) {
            error 'Another build is already running. Only one concurrent build is allowed.'
        }
        timestamps {
            workspace = util.getWorkspace()
            checkout_to = "${workspace}/telematics-cm"
            env_list = util.updateList("WORKSPACE=${workspace}", env_list)
            env_list = util.updateList("BUILD_FILES_URL=${workspace}", env_list)

            // Download telematics-cm
            checkout poll: false, scm: [$class: 'GitSCM', branches: [[name: "${devel_branch}"]],\
            doGenerateSubmoduleConfigurations: false, extensions: [[$class: 'RelativeTargetDirectory',\
            relativeTargetDir: "${checkout_to}"]], submoduleCfg: [],\
            userRemoteConfigs: [[credentialsId: "${credentials}", url: "${remote}"]]]

            /***********************************************/
            stage_name = 'Patch'
            /***********************************************/
            if (currentBuild.result != status_failure && build_stages[stage_name].contains(params.RELEASE_ID)) {
                /* WORKSPACE needs to be calculated for each node execution */
                try {
                    for (release in allowed_patch_releases) {
                        def cas_target_hw = patch_relation[release]['CAS_TARGET_HW']
                        def base_version = patch_relation[release]['BASE_VERSION']
                        timeout(patch_timeout_minutes) {
                            withEnv(env_list) {
                                sh("bash ${checkout_to}/linux/pipeline/HTP_MICROSAR_BINARY_KNIFE.sh ${env.WORKSPACE} \
                                ${env.JOB_BASE_NAME} ${env.GERRIT_CHANGE_NUMBER} ${env.GERRIT_PATCHSET_NUMBER} \
                                ${env.BASELINE_NAME} ${cas_target_hw} ${base_version}")
                            } /* withEnv */
                        } /* timeout */
                    } /* for */
                } catch (err) {
                    echo err.toString()
                    env_list.add('BUILD_STATUS=failed')
                    currentBuild.result = 'FAILURE'
                } /* catch */
            } /* check stage */

            /***********************************************/
            stage_name = 'CreateExecutions'
            /***********************************************/
            if (currentBuild.result != status_failure && allowed_ci_test) {
                stage("${stage_name}")
                {
                    env_list = util.updateEnvironment(stash_name, properties_file, env_list)
                    if (currentBuild.result != status_failure) {
                        onHandlingException('Handling executions creation')
                        {
                            withEnv(env_list) {
                                for (release in allowed_ci_test) {
                                    for (domain in targeted_ci_domains) {
                                        _execKey = "${domain}-${release}"
                                        executions[_execKey] = create_execution("${checkout_to}", release, domain,
                                                                                env_list)
                                    } /* for */
                                } /* for */
                            } /* withEnv */
                        } /* onHandlingException */
                    } /* check currentBuild result */
                } /* stage */
            } /* check stage */
        } /* timestamp */
    } /* patch_node */
} /* end if set_verdict */

/***********************************************/
stage_name = 'TriggerTest'
/***********************************************/
if (currentBuild.result != status_failure && allowed_ci_test) {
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
                    [$class: 'CloneOption', depth: 0, noTags: true, reference: '',\
                    shallow: true, timeout: clone_timeout_minutes],
                    [$class: 'RelativeTargetDirectory', relativeTargetDir: "${checkout_to}"],
                ]
            ]
        )

        /***********************************************/
        stage_name = 'CopyArtifacts'
        /***********************************************/
        if (allowed_ci_test) {
            stage("${stage_name}") {
                for (release in allowed_ci_test) {
                    for (domain in targeted_ci_domains) {
                        _execKey = "${domain}-${release}"
                        if (launched_jobs && launched_jobs[_execKey]) {
                            // Exception inside for try to copy available artifacts, needed for report
                            onHandlingException("Handling copying artifacts from ${_execKey}") {
                                // Get 'build_number' from Build object metadata
                                build_number = launched_jobs[_execKey].number.toString()
                                job_jenkins_path_key = job_base_name_map[_execKey]
                                job_base_name = job_jenkins_path[job_jenkins_path_key]
                                copyArtifacts(projectName: job_base_name, selector: specific(build_number))
                            }
                        } else {
                            echo "Error: An error occured launching ${_execKey} marking build as FAILURE."
                            currentBuild.result = status_failure
                        } /* check if built jobs */
                    } /* for targeted_ci_domains */
                } /* for allowed_ci_test */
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
                    def ret_boot_build = "${env.RET_MICROSAR}"
                    def ret_plat_build = '0'
                    launched_jobs_str = job_base_name_map ? job_base_name_map.values().join(',') : 'null'
                    timestamps {
                        sh("python3 ${checkout_to}/gerrit_patchset_validator.py ${env.GERRIT_CHANGE_ID} review \
                        ${env.GERRIT_PATCHSET_REVISION} ${env.RELEASE_ID} ${ret_boot_build} ${ret_plat_build} \
                        ${launched_jobs_str} ${env.UNTRACKED_FILES} ${env.KW_ISSUES} ${env.KW_BUILD} \
                        ${env.BASELINE_NAME} ${env.BUILD_STATUS} false ${google_test_enabled} \
                        ${env.GOOGLE_TEST_BUILD}")
                    } /* timestamps */
                    util.saveEnvironment(workspace, properties_file, stash_name)
                    env_list = util.updateEnvironment(stash_name, properties_file, env_list)
                    currentBuild.description = "${env.GERRIT_PROJECT} ${env.GERRIT_BRANCH} ${ret_boot_build} \
                                                ${ret_plat_build}"
                } /* withEnv */
            } /* stage */
        } /* check stage */

        /* Print final result before parsing */
        echo "build_status=${build_status}"

        /* Run parser */
        parsing_rule = "${checkout_to}/config/parsing/bolero"
        step([$class: 'LogParserPublisher', failBuildOnError: true, projectRulePath: parsing_rule, \
              unstableOnWarning: true, useProjectRule: true])

        /* Print final result */
        echo "build_status=${build_status}"
    } /* node */
} /* end if set_verdict */
/* End Main Execution */

/****************************************************************************
                                 METHODS
*****************************************************************************/
def get_allowed_test_releases(Map patchRelation, List allowedTest) {
    List allowed_test_filtered = []
    def release_keys = patchRelation.keySet()
    for (release in allowedTest) {
        if (release_keys.contains(release)) {
            allowed_test_filtered.push(release)
        }
    }
    return allowed_test_filtered
}

def get_baseline_name() {
    baseline_name_file = 'baseline_name'
    baseline_name_command = "git describe --tags > ${baseline_name_file}"

    if (isUnix()) { sh "${baseline_name_command}" } else { bat "${baseline_name_command}" }
    baseline_name = readFile("${baseline_name_file}")
    baseline_name = baseline_name.trim() // Remove endline which causes joins to fail
    return baseline_name
} // get_baseline_name

def onHandlingException(String desc, Closure body) {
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

def create_execution(String checkoutTo, String patchedRelease, String domain, List globalEnvList) {
    /*
    * Create a jenkins job execution for parallel triggers
    */
    List env_list = []
    List job_parameter_list = []
    def release_id = ''
    def job_base_name = ''
    String _execKey = ''

    /* Parameters passed to the downstream jobs */
    withEnv(globalEnvList) {
        release_id = "${env.RELEASE_ID}"
        job_parameter_list = [
                string(name: 'RELEASE_ID', value: release_id),
                string(name: 'RELEASE_AUX', value: patchedRelease),
                string(name: 'BASELINE_NAME', value: "${env.BASELINE_NAME}"),
                string(name: 'BUILD_FILES_URL', value: "${env.BUILD_FILES_URL}"),
                string(name: 'BUILD_LOG_URL', value: "${env.BUILD_LOG_URL}"),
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
    release_id = patchedRelease
    release_id = release_id.toUpperCase()
    release_id = release_id.replaceFirst('OTP-', '')
    release_id = release_id.replaceAll('.Y', 'Y')
    job_base_name = 'HTP-' + domain + '-' + release_id + '-CI-TEST'
    //Save job base name to copy artifacts later
    _execKey = "${domain}-${patchedRelease}"
    job_base_name_map[_execKey] = job_base_name
    println(job_base_name_map)

    /* Get the full Jenkins job_name */
    sh("python3 ${checkoutTo}/jenkins_job_finder.py ${job_base_name} true")
    String properties_file = "${job_base_name}.properties"
    stash includes: "${properties_file}", name: job_base_name //Use job_base_name as stash
    env_list = util.updateEnvironment(job_base_name, properties_file, [])
    withEnv(env_list) {
        job_jenkins_path["${job_base_name}"] = env."${job_base_name}"
    }

    //.properties is only used here as bridge to save job_jenkins_path
    sh("[ -f ${properties_file} ] && rm ${properties_file}")

    def cmd = {
        println("Starting ${job_base_name} > ${job_parameter_list}")
        /* explicit 'wait: true' to wait until all launched Jobs finish
         * explicit 'propagate: false' to not mark parent as failed on child Jobs failure.
         */
        launched_jobs[_execKey] = build(
            job: job_jenkins_path[job_base_name],
            wait: true, propagate: false,
            parameters: job_parameter_list)
        println('Ending ' + job_base_name)
    }
    return cmd
}
/* groovylint-enable NestedForLoop */

